package org.example.be.service.administration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Deletes data that has no use after a while so the busiest tables stay small: expired login tokens, old in-app
 * notifications and sent/failed emails (periods in {@code eduscrib.retention}), and the encrypted keys of system PayOS
 * accounts the admin replaced or disconnected (kept a while so late webhooks of old links are still recorded).
 * Business records (attendance, invoices, grades, test attempts) and audit logs are never touched.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DataRetentionService {

    /** Minimum time the keys of a retired system PayOS account are kept. */
    private static final Duration RETIRED_PAYOS_KEYS_KEPT = Duration.ofDays(7);

    /** Rows deleted per statement; each batch commits on its own so locks stay short. */
    private static final int BATCH_SIZE = 5000;

    private final JdbcClient jdbc;
    private final EduscribProperties properties;
    private final ScheduledJobLock jobLock;

    /** Daily job at 03:30 (Vietnam time), after the account cleanup. */
    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Ho_Chi_Minh")
    public void daily() {
        jobLock.runExclusively("data-retention", () -> {
            Map<String, Integer> deleted = purgeExpired(Instant.now());
            if (deleted.values().stream().mapToInt(Integer::intValue).sum() > 0) {
                log.info("Data retention deleted {}", deleted);
            }
        });
    }

    /**
     * Deletes every row past its retention period as of {@code now}, in batches outside any transaction.
     *
     * @return table name → number of rows deleted
     */
    public Map<String, Integer> purgeExpired(Instant now) {
        EduscribProperties.Retention retention = properties.retention();
        Timestamp tokenCutoff = Timestamp.from(now.minus(retention.expiredTokenDays(), ChronoUnit.DAYS));
        Map<String, Integer> deleted = new LinkedHashMap<>();
        deleted.put("refresh_tokens", deleteRefreshTokens(tokenCutoff));
        deleted.put("password_reset_tokens", deleteInBatches("identity.password_reset_tokens", "expires_at < ?", tokenCutoff));
        deleted.put("student_temporary_passwords",
                deleteInBatches("identity.student_temporary_passwords", "expires_at < ?", tokenCutoff));
        deleted.put("in_app_notifications", deleteInBatches("platform.in_app_notifications", "created_at < ?",
                Timestamp.from(now.minus(retention.notificationDays(), ChronoUnit.DAYS))));
        deleted.put("email_deliveries", deleteInBatches("platform.email_deliveries",
                "delivery_status <> 'QUEUED' and created_at < ?",
                Timestamp.from(now.minus(retention.emailDays(), ChronoUnit.DAYS))));
        deleted.put("system_payos_keys", eraseRetiredPayosKeys(now));
        return deleted;
    }

    /**
     * Erases the encrypted keys of system PayOS accounts retired longer than max(7 days, link lifetime + 1 day) ago:
     * by then no link created with them can still be paid or reconciled. The rows themselves stay (checkouts and audit
     * logs point to them).
     *
     * @return number of accounts whose keys were erased
     */
    private int eraseRetiredPayosKeys(Instant now) {
        Duration keep = properties.payosLinkTtl().plusDays(1);
        if (keep.compareTo(RETIRED_PAYOS_KEYS_KEPT) < 0) {
            keep = RETIRED_PAYOS_KEYS_KEPT;
        }
        return jdbc.sql("""
                        update finance.system_payos_accounts
                        set client_id_encrypted = null, api_key_encrypted = null, checksum_key_encrypted = null,
                            keys_erased_at = ?
                        where keys_erased_at is null and retired_at < ?
                        """)
                .params(Timestamp.from(now), Timestamp.from(now.minus(keep)))
                .update();
    }

    /**
     * Deletes rows of {@code table} matching {@code condition} (one {@code ?} bound to {@code cutoff}) until none is
     * left. Table and condition are constants of this class, never user input.
     */
    private int deleteInBatches(String table, String condition, Timestamp cutoff) {
        String sql = "delete from " + table + " where id in (select id from " + table + " where " + condition
                + " order by id limit ?)";
        int total = 0;
        int batch;
        do {
            batch = jdbc.sql(sql).params(cutoff, BATCH_SIZE).update();
            total += batch;
        } while (batch == BATCH_SIZE);
        return total;
    }

    /**
     * Deletes expired refresh tokens in batches. A rotated token points to the token that replaced it, so links to
     * the batch from tokens that stay are cleared first (same statement) to satisfy the foreign key.
     */
    private int deleteRefreshTokens(Timestamp cutoff) {
        int total = 0;
        int batch;
        do {
            batch = jdbc.sql("""
                            with batch as (
                              select id from identity.refresh_tokens where expires_at < ? order by id limit ?
                            ), unlinked as (
                              update identity.refresh_tokens set replaced_by_token_id = null
                              where replaced_by_token_id in (select id from batch) and id not in (select id from batch)
                            )
                            delete from identity.refresh_tokens where id in (select id from batch)
                            """)
                    .params(cutoff, BATCH_SIZE).update();
            total += batch;
        } while (batch == BATCH_SIZE);
        return total;
    }
}
