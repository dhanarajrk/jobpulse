package com.jobpulse.resume;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.messaging.ManualAck;
import com.jobpulse.common.messaging.Messages;
import com.jobpulse.common.messaging.Messaging;
import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/** Purges profiles on user.deleted. Natural idempotency: deleting by owner twice is a no-op. */
@Component
public class UserDeletedConsumer {

    private final ProfileService profiles;
    private final ObjectMapper mapper;
    private final ManualAck manual;

    public UserDeletedConsumer(ProfileService profiles, ObjectMapper mapper, ManualAck manual) {
        this.profiles = profiles;
        this.mapper = mapper;
        this.manual = manual;
    }

    @RabbitListener(queues = Messaging.RESUME_USER_DELETED, ackMode = "MANUAL")
    public void onMessage(Message message, Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        manual.handle(channel, deliveryTag, () -> {
            var envelope = Messages.parse(mapper, new String(message.getBody(), StandardCharsets.UTF_8));
            profiles.deleteAllForUser(Messages.payloadId(envelope, "userId"));
        });
    }
}
