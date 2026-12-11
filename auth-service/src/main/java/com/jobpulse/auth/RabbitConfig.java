package com.jobpulse.auth;

import com.jobpulse.common.messaging.Messaging;
import org.springframework.amqp.core.Declarable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Auth only publishes events; consumers declare their own queues and bindings. */
@Configuration
public class RabbitConfig {

    @Bean
    Declarable eventsExchange() {
        return Messaging.eventsExchange();
    }
}
