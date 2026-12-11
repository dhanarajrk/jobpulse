package com.jobpulse.jobs;

import com.jobpulse.common.messaging.Messaging;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    @Bean
    Declarable eventsExchange() {
        return Messaging.eventsExchange();
    }

    @Bean
    Declarable dlxExchange() {
        return Messaging.dlxExchange();
    }

    @Bean
    Queue userDeletedQueue() {
        return Messaging.queue(Messaging.AGGREGATOR_USER_DELETED);
    }

    @Bean
    Queue userDeletedDlq() {
        return Messaging.dlq(Messaging.AGGREGATOR_USER_DELETED);
    }

    @Bean
    Declarable userDeletedBinding() {
        return Messaging.eventBinding(userDeletedQueue());
    }

    @Bean
    Declarable userDeletedDlqBinding() {
        return Messaging.dlqBinding(Messaging.AGGREGATOR_USER_DELETED);
    }
}
