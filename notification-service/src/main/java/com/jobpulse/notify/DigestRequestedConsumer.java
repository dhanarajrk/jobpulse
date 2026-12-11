package com.jobpulse.notify;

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

@Component
public class DigestRequestedConsumer {

    private final DigestWorkerService worker;
    private final ObjectMapper mapper;
    private final ManualAck manual;

    public DigestRequestedConsumer(DigestWorkerService worker, ObjectMapper mapper, ManualAck manual) {
        this.worker = worker;
        this.mapper = mapper;
        this.manual = manual;
    }

    @RabbitListener(queues = Messaging.DIGEST_REQUESTED, ackMode = "MANUAL")
    public void onMessage(Message message, Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        manual.handle(channel, deliveryTag, () -> worker.handleDigestRequested(
                Messages.parse(mapper, new String(message.getBody(), StandardCharsets.UTF_8))));
    }
}
