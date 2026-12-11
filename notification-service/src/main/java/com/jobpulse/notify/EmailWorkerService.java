package com.jobpulse.notify;

import com.fasterxml.jackson.databind.JsonNode;
import com.jobpulse.common.dto.EventEnvelope;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.messaging.Messages;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consumes email.send: sends the digest email, records digest_log, marks the run. Idempotent by message id. */
@Service
public class EmailWorkerService {

    private final SavedSearchRepository searches;
    private final DigestLogRepository digestLogs;
    private final ProcessedMessageRepository processed;
    private final DigestMailer mailer;
    private final UnsubscribeTokenService tokens;
    private final NotifyProperties props;
    private final Clock clock;

    public EmailWorkerService(SavedSearchRepository searches, DigestLogRepository digestLogs,
            ProcessedMessageRepository processed, DigestMailer mailer,
            UnsubscribeTokenService tokens, NotifyProperties props, Clock clock) {
        this.searches = searches;
        this.digestLogs = digestLogs;
        this.processed = processed;
        this.mailer = mailer;
        this.tokens = tokens;
        this.props = props;
        this.clock = clock;
    }

    @Transactional
    public void handleEmailSend(EventEnvelope envelope) {
        if (processed.existsById(envelope.messageId())) {
            return;
        }
        UUID savedSearchId = Messages.payloadId(envelope, "savedSearchId");
        var found = searches.findById(savedSearchId);
        if (found.isEmpty()) {
            processed.save(new ProcessedMessage(envelope.messageId()));
            return;
        }
        SavedSearch search = found.get();
        List<ScoredJobDto> jobs = parseJobs(envelope.payload());
        String unsubscribeUrl = props.appBaseUrl() + "/api/unsubscribe?token=" + tokens.createToken(search.getId());
        mailer.send(search, jobs, unsubscribeUrl);
        Instant now = clock.instant();
        digestLogs.saveAll(jobs.stream()
                .map(job -> new DigestLog(search.getId(), job.id(), now)).toList());
        search.markRun(now);
        searches.save(search);
        processed.save(new ProcessedMessage(envelope.messageId()));
    }

    private static List<ScoredJobDto> parseJobs(JsonNode payload) {
        List<ScoredJobDto> jobs = new ArrayList<>();
        JsonNode array = payload == null ? null : payload.get("jobs");
        if (array == null || !array.isArray()) {
            throw new IllegalArgumentException("Missing jobs array");
        }
        for (JsonNode node : array) {
            Instant postedAt = node.hasNonNull("postedAt") ? Instant.parse(node.get("postedAt").asText()) : null;
            jobs.add(new ScoredJobDto(text(node, "id"), "digest", text(node, "title"), text(node, "company"),
                    text(node, "location"), null, null, null, false, null, null, "", text(node, "applyUrl"),
                    postedAt, null, List.of(),
                    node.hasNonNull("score") ? node.get("score").asDouble() : 0.0,
                    List.of(), List.of(), List.of()));
        }
        return jobs;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText();
    }
}
