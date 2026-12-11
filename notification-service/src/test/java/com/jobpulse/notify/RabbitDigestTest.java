package com.jobpulse.notify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.CreateSearchRequest;
import com.jobpulse.common.dto.EventEnvelope;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.dto.SkillDto;
import com.jobpulse.common.messaging.Messaging;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Digest pipeline through RabbitMQ (spec 21.3): digest.requested -> email.send -> mailer, with DLQ replay. */
@SpringBootTest(properties = {
        "jobpulse.messaging.retry-delay-ms=10",
        "jobpulse.notify.signing-key=test-secret",
        "jobpulse.notify.app-base-url=http://localhost:5173",
        "jobpulse.notify.from=digest@localhost",
        "jobpulse.notify.min-score=50"})
@Testcontainers(disabledWithoutDocker = true)
class RabbitDigestTest {

    private static final Instant NOW = Instant.parse("2026-01-01T07:30:00Z");

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.4-management-alpine")
            .withAdminUser("guest").withAdminPassword("guest");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @MockBean
    private JobSearchClient jobSearchClient;
    @MockBean
    private DigestMailer mailer;

    @Autowired
    private SavedSearchRepository searches;
    @Autowired
    private DigestLogRepository digestLogs;
    @Autowired
    private DigestPublisher publisher;
    @Autowired
    private RabbitTemplate template;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private AmqpAdmin amqpAdmin;

    @BeforeEach
    void setUp() throws Exception {
        for (String queue : List.of(Messaging.DIGEST_REQUESTED, Messaging.EMAIL_SEND,
                Messaging.NOTIFY_USER_DELETED, Messaging.EMAIL_SEND + ".dlq", Messaging.DIGEST_REQUESTED + ".dlq")) {
            amqpAdmin.purgeQueue(queue, false);
        }
        when(jobSearchClient.run(any(), any())).thenReturn(List.of(scored("j1", 80), scored("j2", 30)));
    }

    private ScoredJobDto scored(String id, double score) {
        return new ScoredJobDto(id, "test", "Java Developer", "Acme", "Pune, India", "IN", "Maharashtra", "Pune",
                false, "full-time", null, "", "https://example.com/" + id, NOW, NOW, List.of("Java"),
                score, List.of(), List.of(), List.of());
    }

    private SavedSearch insertSearch(UUID ownerId, String name) throws Exception {
        ProfileDto snapshot = new ProfileDto("Test User", 24, false, List.of("Java Developer"),
                List.of(new SkillDto("Java", "language", "advanced", "x")),
                "IN", "Maharashtra", List.of("Pune"), List.of());
        String params = mapper.writeValueAsString(new CreateSearchRequest(UUID.randomUUID(), 7, "IN",
                "Maharashtra", List.of("Pune"), "city", true, false, false, false));
        return searches.save(new SavedSearch(UUID.randomUUID(), ownerId, "me@example.com", name,
                mapper.writeValueAsString(snapshot), params, true));
    }

    @Test
    void digestTravelsThroughQueuesToMailer() throws Exception {
        SavedSearch search = insertSearch(UUID.randomUUID(), "Java jobs");

        publisher.publishDigestRequested(search.getId());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                verify(mailer, times(1)).send(argThat(s -> s.getId().equals(search.getId())), anyList(), anyString()));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(digestLogs.findJobIdsBySavedSearchId(search.getId())).containsExactly("j1"));
        assertThat(searches.findById(search.getId()).orElseThrow().getLastRunAt()).isNotNull();
    }

    @Test
    void redeliveredEmailSendDoesNotSendSecondEmail() throws Exception {
        SavedSearch search = insertSearch(UUID.randomUUID(), "Java jobs again");
        UUID emailId = UUID.randomUUID();

        publisher.publishEmailSend(emailId, search.getId(), List.of(scored("j9", 90)));
        publisher.publishEmailSend(emailId, search.getId(), List.of(scored("j9", 90)));

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(digestLogs.findJobIdsBySavedSearchId(search.getId())).containsExactly("j9"));
        Thread.sleep(1500);
        verify(mailer, times(1)).send(argThat(s -> s.getId().equals(search.getId())), anyList(), anyString());
    }

    @Test
    void poisonMessageEndsInDeadLetterQueue() {
        template.convertAndSend("", Messaging.EMAIL_SEND, "this is not json");

        Awaitility.await().atMost(Duration.ofSeconds(30))
                .until(() -> template.receive(Messaging.EMAIL_SEND + ".dlq", 1000) != null);
    }

    @Test
    void userDeletedPurgesOnlyThatUsersSearches() throws Exception {
        UUID deleted = UUID.randomUUID();
        UUID kept = UUID.randomUUID();
        insertSearch(deleted, "Gone search");
        SavedSearch keptSearch = insertSearch(kept, "Kept search");

        var payload = mapper.createObjectNode();
        payload.put("userId", deleted.toString());
        var envelope = new EventEnvelope(UUID.randomUUID(), Messaging.USER_DELETED, 1, Instant.now(), payload);
        com.jobpulse.common.messaging.Messages.sendConfirmed(template, mapper,
                Messaging.EVENTS_EXCHANGE, Messaging.USER_DELETED, envelope);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(searches.findByOwnerIdOrderByCreatedAtAsc(deleted)).isEmpty();
            assertThat(searches.findById(keptSearch.getId())).isPresent();
        });
    }

    @Test
    void deadLetteredEmailCanBeReplayedFromDlq() throws Exception {
        SavedSearch search = insertSearch(UUID.randomUUID(), "Poison Search");
        doThrow(new IllegalStateException("smtp down"))
                .when(mailer).send(argThat(s -> "Poison Search".equals(s.getName())), anyList(), anyString());

        publisher.publishEmailSend(UUID.randomUUID(), search.getId(), List.of(scored("j7", 70)));

        // Wait for the message to land in the DLQ after 3 failed attempts.
        Message[] captured = new Message[1];
        Awaitility.await().atMost(Duration.ofSeconds(30)).until(() -> {
            captured[0] = template.receive(Messaging.EMAIL_SEND + ".dlq", 1000);
            return captured[0] != null;
        });

        // Runbook replay: fix the cause (mailer healthy again), republish the DLQ payload unchanged.
        doNothing().when(mailer).send(any(SavedSearch.class), anyList(), anyString());
        template.send("", Messaging.EMAIL_SEND, captured[0]);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(digestLogs.findJobIdsBySavedSearchId(search.getId())).containsExactly("j7"));
        assertThat(new String(captured[0].getBody(), StandardCharsets.UTF_8)).contains(search.getId().toString());
    }
}
