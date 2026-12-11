package com.jobpulse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.when;

import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.messaging.Messaging;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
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

/** Outbox: deletion writes the event in the same tx; the relay publishes only after a broker confirm. */
@SpringBootTest(properties = {
        "jobpulse.messaging.retry-delay-ms=10",
        "jobpulse.messaging.outbox-delay-ms=60000"})
@Testcontainers(disabledWithoutDocker = true)
class OutboxRelayTest {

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
    private OwnerResolver ownerResolver;

    @Autowired
    private AppUserRepository users;
    @Autowired
    private RefreshTokenRepository refreshTokens;
    @Autowired
    private OutboxEventRepository outbox;
    @Autowired
    private AccountService accountService;
    @Autowired
    private OutboxRelay relay;
    @Autowired
    private RabbitTemplate template;
    @Autowired
    private AmqpAdmin amqpAdmin;

    @BeforeEach
    void declareConsumerQueue() {
        // Auth declares only the exchange; the consumer queue is declared here like resume-service would.
        amqpAdmin.declareQueue(Messaging.queue(Messaging.RESUME_USER_DELETED));
        amqpAdmin.declareBinding(Messaging.eventBinding(Messaging.queue(Messaging.RESUME_USER_DELETED)));
        amqpAdmin.purgeQueue(Messaging.RESUME_USER_DELETED, false);
    }

    @Test
    void deletionWritesOutboxRowAndRelayPublishesIt() {
        UUID userId = UUID.randomUUID();
        users.saveAndFlush(new AppUser(userId, "sub-" + userId, "gone@example.com", "Gone"));
        refreshTokens.saveAndFlush(new RefreshToken(UUID.randomUUID(), userId, UUID.randomUUID(),
                "hash-" + userId, Instant.now().plusSeconds(3600)));
        when(ownerResolver.currentOwnerId()).thenReturn(userId);

        accountService.deleteCurrentUser();

        assertThat(users.findById(userId)).isEmpty();
        var rows = outbox.findByPublishedAtIsNullOrderByCreatedAtAsc();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getType()).isEqualTo(Messaging.USER_DELETED);
        assertThat(rows.get(0).getPayload()).contains(userId.toString());

        relay.publishPending();

        var message = template.receive(Messaging.RESUME_USER_DELETED, 5000);
        assertThat(message).isNotNull();
        assertThat(new String(message.getBody(), StandardCharsets.UTF_8)).contains(userId.toString());
        assertThat(outbox.findById(rows.get(0).getId()).orElseThrow().getPublishedAt()).isNotNull();
    }

    @Test
    void relayPublishesAfterBrokerRestart() throws Exception {
        UUID userId = UUID.randomUUID();
        OutboxEvent row = outbox.saveAndFlush(new OutboxEvent(UUID.randomUUID(), Messaging.USER_DELETED,
                "{\"userId\":\"" + userId + "\"}"));

        RABBIT.execInContainer("rabbitmqctl", "stop_app");
        relay.publishPending();
        assertThat(outbox.findById(row.getId()).orElseThrow().getPublishedAt()).isNull();

        RABBIT.execInContainer("rabbitmqctl", "start_app");
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            relay.publishPending();
            assertThat(outbox.findById(row.getId()).orElseThrow().getPublishedAt()).isNotNull();
        });
        var message = template.receive(Messaging.RESUME_USER_DELETED, 5000);
        assertThat(message).isNotNull();
        assertThat(new String(message.getBody(), StandardCharsets.UTF_8)).contains(userId.toString());
    }
}
