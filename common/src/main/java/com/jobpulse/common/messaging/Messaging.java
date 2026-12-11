package com.jobpulse.common.messaging;

import java.util.Map;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

/** Topology names and builders shared by publishers and consumers (spec 21.3). */
public final class Messaging {

    public static final String EVENTS_EXCHANGE = "jobfinder.events";
    public static final String DLX_EXCHANGE = "jobfinder.dlx";
    public static final String USER_DELETED = "user.deleted";
    public static final String DIGEST_REQUESTED = "digest.requested";
    public static final String EMAIL_SEND = "email.send";
    public static final String RESUME_USER_DELETED = "resume.user-deleted";
    public static final String NOTIFY_USER_DELETED = "notify.user-deleted";
    public static final String AGGREGATOR_USER_DELETED = "aggregator.user-deleted";

    private Messaging() {
    }

    public static TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE, true, false);
    }

    public static DirectExchange dlxExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    /** Durable work/event queue; failures dead-letter to {@code <name>.dlq} via the DLX. */
    public static Queue queue(String name) {
        return new Queue(name, true, false, false, Map.of(
                "x-dead-letter-exchange", DLX_EXCHANGE,
                "x-dead-letter-routing-key", name + ".dlq"));
    }

    public static Queue dlq(String name) {
        return new Queue(name + ".dlq", true);
    }

    public static Binding eventBinding(Queue queue) {
        return BindingBuilder.bind(queue).to(eventsExchange()).with(USER_DELETED);
    }

    public static Binding dlqBinding(String queueName) {
        return BindingBuilder.bind(dlq(queueName)).to(new DirectExchange(DLX_EXCHANGE, true, false))
                .with(queueName + ".dlq");
    }
}
