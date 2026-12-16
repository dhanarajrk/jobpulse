package com.jobpulse.notify;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** A job the user marked as applied, snapshotted so the tracking page works after the search is gone. */
@Entity
@Table(name = "job_application")
public class JobApplication {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "job_id", nullable = false)
    private String jobId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "company")
    private String company;

    @Column(name = "location")
    private String location;

    @Column(name = "apply_url")
    private String applyUrl;

    @Column(name = "source")
    private String source;

    @Column(name = "profile_id", nullable = false)
    private UUID profileId;

    @Column(name = "profile_label", nullable = false)
    private String profileLabel;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ApplicationStatus status;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected JobApplication() {
    }

    public JobApplication(UUID id, UUID ownerId, String jobId, String title, String company, String location,
            String applyUrl, String source, UUID profileId, String profileLabel, ApplicationStatus status) {
        this.id = id;
        this.ownerId = ownerId;
        this.jobId = jobId;
        this.title = title;
        this.company = company;
        this.location = location;
        this.applyUrl = applyUrl;
        this.source = source;
        this.profileId = profileId;
        this.profileLabel = profileLabel;
        this.status = status;
    }

    public void setStatus(ApplicationStatus status) {
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getJobId() {
        return jobId;
    }

    public String getTitle() {
        return title;
    }

    public String getCompany() {
        return company;
    }

    public String getLocation() {
        return location;
    }

    public String getApplyUrl() {
        return applyUrl;
    }

    public String getSource() {
        return source;
    }

    public UUID getProfileId() {
        return profileId;
    }

    public String getProfileLabel() {
        return profileLabel;
    }

    public ApplicationStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
