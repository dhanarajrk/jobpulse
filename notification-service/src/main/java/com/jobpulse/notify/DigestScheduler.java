package com.jobpulse.notify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Daily 07:30 Asia/Kolkata run (DIGEST_CRON), at most one instance at a time via a Postgres advisory lock. */
@Service
public class DigestScheduler {

    private static final Logger log = LoggerFactory.getLogger(DigestScheduler.class);
    private static final long LOCK_KEY = 727_272L;

    private final DigestService digestService;
    private final DataSource dataSource;

    public DigestScheduler(DigestService digestService, DataSource dataSource) {
        this.digestService = digestService;
        this.dataSource = dataSource;
    }

    @Scheduled(cron = "${DIGEST_CRON:0 30 7 * * *}", zone = "Asia/Kolkata")
    public void runDueDigests() {
        try (Connection connection = dataSource.getConnection()) {
            if (!tryLock(connection)) {
                log.info("Digest run skipped: another instance holds the lock");
                return;
            }
            try {
                digestService.publishDueDigests();
            } finally {
                unlock(connection);
            }
        } catch (Exception e) {
            log.warn("Digest schedule failed: {}", e.getClass().getSimpleName());
        }
    }

    private boolean tryLock(Connection connection) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("select pg_try_advisory_lock(?)")) {
            statement.setLong(1, LOCK_KEY);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }

    private void unlock(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement("select pg_advisory_unlock(?)")) {
            statement.setLong(1, LOCK_KEY);
            statement.executeQuery();
        } catch (Exception e) {
            log.warn("Digest unlock failed: {}", e.getClass().getSimpleName());
        }
    }
}
