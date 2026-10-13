package org.example.be.service.scheduling;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Keeps a scheduled job from running on two app instances at the same time, using PostgreSQL advisory locks keyed by
 * the job name (no extra table or dependency). A job that cannot get the lock is skipped, not queued.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledJobLock {

    private final DataSource dataSource;
    private final JdbcClient jdbc;

    /**
     * Runs a job that manages its own transactions while holding a session-level lock on a dedicated connection.
     *
     * @return false when another instance holds the lock and the job was skipped
     */
    public boolean runExclusively(String jobName, Runnable job) {
        try (Connection connection = dataSource.getConnection()) {
            if (!advisoryLock(connection, "select pg_try_advisory_lock(hashtext(?))", jobName)) {
                log.info("Job {} skipped: running on another instance", jobName);
                return false;
            }
            try {
                job.run();
                return true;
            } finally {
                advisoryLock(connection, "select pg_advisory_unlock(hashtext(?))", jobName);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot lock job " + jobName, e);
        }
    }

    /**
     * Takes a lock held until the current transaction ends; for jobs that run in one transaction.
     *
     * @return false when another instance holds the lock (the caller should return without doing anything)
     */
    public boolean tryLockForTransaction(String jobName) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("tryLockForTransaction needs an active transaction");
        }
        boolean locked = Boolean.TRUE.equals(jdbc.sql("select pg_try_advisory_xact_lock(hashtext(?))")
                .param(jobName).query(Boolean.class).single());
        if (!locked) {
            log.info("Job {} skipped: running on another instance", jobName);
        }
        return locked;
    }

    /** Runs a lock/unlock function on the connection and returns its boolean result. */
    private static boolean advisoryLock(Connection connection, String sql, String jobName) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, jobName);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }
}
