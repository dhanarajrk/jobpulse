package com.jobpulse.notify;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Embeddable
public class DigestLogId implements Serializable {

    @Column(name = "saved_search_id", nullable = false)
    private UUID savedSearchId;

    @Column(name = "job_id", nullable = false)
    private String jobId;

    protected DigestLogId() {
    }

    public DigestLogId(UUID savedSearchId, String jobId) {
        this.savedSearchId = savedSearchId;
        this.jobId = jobId;
    }

    public UUID getSavedSearchId() {
        return savedSearchId;
    }

    public String getJobId() {
        return jobId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof DigestLogId that
                && Objects.equals(savedSearchId, that.savedSearchId)
                && Objects.equals(jobId, that.jobId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(savedSearchId, jobId);
    }
}
