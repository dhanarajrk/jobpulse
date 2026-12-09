package com.jobpulse.resume;

import java.time.Duration;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Profiles of anonymous visitors live 24 hours, matching the owner cookie. */
@Component
public class ProfileCleanupJob {

    static final Duration RETENTION = Duration.ofHours(24);

    private final CandidateProfileRepository repository;

    public ProfileCleanupJob(CandidateProfileRepository repository) {
        this.repository = repository;
    }

    @Scheduled(cron = "${jobpulse.profile.cleanup-cron:0 15 * * * *}")
    @Transactional
    public void deleteExpiredProfiles() {
        repository.deleteByCreatedAtBefore(Instant.now().minus(RETENTION));
    }
}
