package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** With RabbitMQ stopped the context still loads and search-state purge is a safe no-op (spec 21.3). */
@SpringBootTest(properties = {
        "spring.rabbitmq.host=127.0.0.1",
        "spring.rabbitmq.port=1",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=6399",
        "spring.data.redis.password="})
class RabbitDownContextTest {

    @Autowired
    private SearchService searches;

    @Test
    void contextLoadsAndPurgeWorksWithoutBroker() {
        assertThatCode(() -> searches.purgeForUser(UUID.randomUUID())).doesNotThrowAnyException();
    }
}
