package com.jobpulse.notify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jobpulse.common.dto.EventEnvelope;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.messaging.Messages;
import com.jobpulse.common.messaging.Messaging;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/** Publishes digest.requested and email.send with broker confirms. Only fields the mailer needs travel. */
@Component
public class DigestPublisher {

    private final RabbitTemplate template;
    private final ObjectMapper mapper;

    public DigestPublisher(RabbitTemplate template, ObjectMapper mapper) {
        this.template = template;
        this.mapper = mapper;
    }

    public void publishDigestRequested(UUID savedSearchId) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("savedSearchId", savedSearchId.toString());
        var envelope = new EventEnvelope(UUID.randomUUID(), Messaging.DIGEST_REQUESTED, 1,
                Instant.now(), payload);
        Messages.sendConfirmed(template, mapper, "", Messaging.DIGEST_REQUESTED, envelope);
    }

    public void publishEmailSend(UUID messageId, UUID savedSearchId, List<ScoredJobDto> jobs) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("savedSearchId", savedSearchId.toString());
        ArrayNode array = payload.putArray("jobs");
        for (ScoredJobDto job : jobs) {
            ObjectNode node = array.addObject();
            node.put("id", text(job.id()));
            node.put("title", text(job.title()));
            node.put("company", text(job.company()));
            node.put("location", text(job.location()));
            node.put("score", job.score());
            if (job.postedAt() != null) {
                node.put("postedAt", job.postedAt().toString());
            }
            node.put("applyUrl", text(job.applyUrl()));
        }
        var envelope = new EventEnvelope(messageId, Messaging.EMAIL_SEND, 1, Instant.now(), payload);
        Messages.sendConfirmed(template, mapper, "", Messaging.EMAIL_SEND, envelope);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
