package com.jobpulse.resume;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.EventEnvelope;
import com.jobpulse.common.messaging.Messages;
import com.jobpulse.common.messaging.Messaging;
import java.time.Instant;
import java.time.Duration;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** user.deleted waits in the queue while the consumer is down, then purges only that user (spec 21.3). */
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "jobpulse.messaging.retry-delay-ms=10"})
@Testcontainers(disabledWithoutDocker = true)
class RabbitUserDeletedTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.4-management-alpine")
            .withAdminUser("guest").withAdminPassword("guest");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
    }

    @Autowired
    private CandidateProfileRepository repository;
    @Autowired
    private RabbitTemplate template;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private RabbitListenerEndpointRegistry listeners;

    @Test
    void purgesOnlyDeletedUserAfterConsumerReturns() {
        UUID deleted = UUID.randomUUID();
        UUID kept = UUID.randomUUID();
        repository.save(new CandidateProfile(UUID.randomUUID(), deleted, "{\"fullName\":\"Gone\"}"));
        repository.save(new CandidateProfile(UUID.randomUUID(), kept, "{\"fullName\":\"Kept\"}"));

        var payload = mapper.createObjectNode();
        payload.put("userId", deleted.toString());
        var envelope = new EventEnvelope(UUID.randomUUID(), Messaging.USER_DELETED, 1, Instant.now(), payload);
        Messages.sendConfirmed(template, mapper, Messaging.EVENTS_EXCHANGE, Messaging.USER_DELETED, envelope);

        // Consumer still down: nothing purged yet, the message is waiting in the queue.
        assertThat(repository.findAll().stream().map(CandidateProfile::getOwnerId)).containsExactlyInAnyOrder(deleted, kept);

        listeners.start();
        Awaitility.await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(repository.findAll().stream().map(CandidateProfile::getOwnerId)).containsExactly(kept));
    }
}
