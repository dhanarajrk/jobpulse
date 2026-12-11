package com.jobpulse.notify;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SavedSearchRepository extends JpaRepository<SavedSearch, UUID> {

    List<SavedSearch> findByOwnerIdOrderByCreatedAtAsc(UUID ownerId);

    long countByOwnerId(UUID ownerId);

    void deleteByOwnerId(UUID ownerId);

    /** Enabled digests not run in the last 20 hours: never-run rows count as due. */
    @Query("select s from SavedSearch s where s.digestEnabled = true "
            + "and (s.lastRunAt is null or s.lastRunAt < :cutoff) order by s.createdAt asc")
    List<SavedSearch> findDueDigests(@Param("cutoff") Instant cutoff);
}
