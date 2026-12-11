package com.jobpulse.notify;

import com.jobpulse.common.dto.EventEnvelope;
import com.jobpulse.common.messaging.Messages;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consumes digest.requested: runs the search, then publishes email.send (or just marks the run). */
@Service
public class DigestWorkerService {

    private final SavedSearchRepository searches;
    private final ProcessedMessageRepository processed;
    private final DigestService digestService;
    private final DigestPublisher publisher;
    private final Clock clock;

    public DigestWorkerService(SavedSearchRepository searches, ProcessedMessageRepository processed,
            DigestService digestService, DigestPublisher publisher, Clock clock) {
        this.searches = searches;
        this.processed = processed;
        this.digestService = digestService;
        this.publisher = publisher;
        this.clock = clock;
    }

    @Transactional
    public void handleDigestRequested(EventEnvelope envelope) {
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
        List<com.jobpulse.common.dto.ScoredJobDto> fresh = digestService.findFreshJobs(search);
        if (fresh.isEmpty()) {
            search.markRun(clock.instant());
            searches.save(search);
        } else {
            // Deterministic email id: a redelivery of digest.requested republishes email.send
            // with the same message id, which the mailer step then dedupes.
            UUID emailId = UUID.nameUUIDFromBytes(
                    ("email.send:" + envelope.messageId()).getBytes(StandardCharsets.UTF_8));
            publisher.publishEmailSend(emailId, search.getId(), fresh);
        }
        processed.save(new ProcessedMessage(envelope.messageId()));
    }
}
