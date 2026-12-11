package com.jobpulse.notify;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A saved search with a profile snapshot, so digests work after the profile changes (spec 21.2). */
@Entity
@Table(name = "saved_search")
public class SavedSearch {

    @Id
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "owner_email")
    private String ownerEmail;

    @Column(name = "name", nullable = false)
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "profile_snapshot", nullable = false, columnDefinition = "jsonb")
    private String profileSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "search_params", nullable = false, columnDefinition = "jsonb")
    private String searchParams;

    @Column(name = "digest_enabled", nullable = false)
    private boolean digestEnabled;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected SavedSearch() {
    }

    public SavedSearch(UUID id, UUID ownerId, String ownerEmail, String name, String profileSnapshot,
            String searchParams, boolean digestEnabled) {
        this.id = id;
        this.ownerId = ownerId;
        this.ownerEmail = ownerEmail;
        this.name = name;
        this.profileSnapshot = profileSnapshot;
        this.searchParams = searchParams;
        this.digestEnabled = digestEnabled;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void setDigestEnabled(boolean digestEnabled) {
        this.digestEnabled = digestEnabled;
    }

    public void markRun(Instant at) {
        this.lastRunAt = at;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public String getOwnerEmail() {
        return ownerEmail;
    }

    public String getName() {
        return name;
    }

    public String getProfileSnapshot() {
        return profileSnapshot;
    }

    public String getSearchParams() {
        return searchParams;
    }

    public boolean isDigestEnabled() {
        return digestEnabled;
    }

    public Instant getLastRunAt() {
        return lastRunAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
