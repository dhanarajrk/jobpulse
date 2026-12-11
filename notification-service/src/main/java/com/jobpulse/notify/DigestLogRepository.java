package com.jobpulse.notify;

import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DigestLogRepository extends JpaRepository<DigestLog, DigestLogId> {

    @Query("select d.id.jobId from DigestLog d where d.id.savedSearchId = :savedSearchId")
    Set<String> findJobIdsBySavedSearchId(@Param("savedSearchId") UUID savedSearchId);

    @Modifying
    @Query("delete from DigestLog d where d.id.savedSearchId = :savedSearchId")
    void deleteBySavedSearchId(@Param("savedSearchId") UUID savedSearchId);
}
