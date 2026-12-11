package com.jobpulse.notify;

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
        return Messaging.queue(Messaging.NOTIFY_USER_DELETED);
    }

    @Bean
    Queue userDeletedDlq() {
        return Messaging.dlq(Messaging.NOTIFY_USER_DELETED);
    }

    @Bean
    Declarable userDeletedBinding() {
        return Messaging.eventBinding(userDeletedQueue());
    }

    @Bean
    Declarable userDeletedDlqBinding() {
        return Messaging.dlqBinding(Messaging.NOTIFY_USER_DELETED);
    }

    @Bean
    Queue digestRequestedQueue() {
        return Messaging.queue(Messaging.DIGEST_REQUESTED);
    }

    @Bean
    Queue digestRequestedDlq() {
        return Messaging.dlq(Messaging.DIGEST_REQUESTED);
    }

    @Bean
    Declarable digestRequestedDlqBinding() {
        return Messaging.dlqBinding(Messaging.DIGEST_REQUESTED);
    }

    @Bean
    Queue emailSendQueue() {
        return Messaging.queue(Messaging.EMAIL_SEND);
    }

    @Bean
    Queue emailSendDlq() {
        return Messaging.dlq(Messaging.EMAIL_SEND);
    }

    @Bean
    Declarable emailSendDlqBinding() {
        return Messaging.dlqBinding(Messaging.EMAIL_SEND);
    }
}
