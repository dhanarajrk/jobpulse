package com.jobpulse.notify;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One row per job already emailed for a saved search; this is what stops duplicates (spec 21.3). */
@Entity
@Table(name = "digest_log")
public class DigestLog {

    @EmbeddedId
    private DigestLogId id;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    protected DigestLog() {
    }

    public DigestLog(UUID savedSearchId, String jobId, Instant sentAt) {
        this.id = new DigestLogId(savedSearchId, jobId);
        this.sentAt = sentAt;
    }

    public DigestLogId getId() {
        return id;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
