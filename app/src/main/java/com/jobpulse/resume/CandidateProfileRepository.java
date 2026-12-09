package com.jobpulse.resume;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CandidateProfileRepository extends JpaRepository<CandidateProfile, UUID> {

    long deleteByCreatedAtBefore(Instant cutoff);
}
