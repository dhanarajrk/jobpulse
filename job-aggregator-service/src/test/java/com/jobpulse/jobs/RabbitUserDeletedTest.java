package com.jobpulse.jobs;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.EventEnvelope;
import com.jobpulse.common.messaging.Messages;
import com.jobpulse.common.messaging.Messaging;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** user.deleted waits in the queue while the consumer is down, then purges that user's search state. */
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "jobpulse.messaging.retry-delay-ms=10",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=6399",
        "spring.data.redis.password="})
@Testcontainers(disabledWithoutDocker = true)
class RabbitUserDeletedTest {

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4.4-management-alpine")
            .withAdminUser("guest").withAdminPassword("guest");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @MockBean
    private SearchStateStore store;

    @Autowired
    private RabbitTemplate template;
    @Autowired
    private ObjectMapper mapper;
    @Autowired
    private RabbitListenerEndpointRegistry listeners;

    @Test
    void purgesUserStateAfterConsumerReturns() {
        UUID deleted = UUID.randomUUID();
        var payload = mapper.createObjectNode();
        payload.put("userId", deleted.toString());
        var envelope = new EventEnvelope(UUID.randomUUID(), Messaging.USER_DELETED, 1, Instant.now(), payload);
        Messages.sendConfirmed(template, mapper, Messaging.EVENTS_EXCHANGE, Messaging.USER_DELETED, envelope);

        verify(store, never()).deleteByOwner(deleted);
        listeners.start();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> verify(store).deleteByOwner(deleted));
    }
}
