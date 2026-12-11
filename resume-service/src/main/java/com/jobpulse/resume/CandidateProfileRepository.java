package com.jobpulse.resume;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CandidateProfileRepository extends JpaRepository<CandidateProfile, UUID> {

    void deleteByOwnerId(UUID ownerId);
}
