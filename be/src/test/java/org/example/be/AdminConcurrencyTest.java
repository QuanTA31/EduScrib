package org.example.be;

import org.example.be.auth.dto.AuthDtos.LoginRequest;
import org.example.be.auth.security.Totp;
import org.example.be.auth.service.TwoFactorService;
import org.example.be.exception.ApiException;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Parallel wrong-password / wrong-2FA-code attempts against the admin. These tests run WITHOUT the usual test
 * transaction (real threads need committed data) and restore the admin row in {@link #restoreAdmin()}.
 */
class AdminConcurrencyTest extends IntegrationTest {

    private static final int ATTEMPTS = 10;

    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private TwoFactorService twoFactorService;

    /** Undoes any committed change: lockout, counter, 2FA settings and sessions of the admin. */
    @AfterEach
    void restoreAdmin() {
        Long id = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        jdbc.sql("delete from identity.two_factor_recovery_codes where user_id = ?").param(id).update();
        jdbc.sql("delete from identity.user_two_factor_settings where user_id = ?").param(id).update();
        jdbc.sql("update identity.users set failed_login_count = 0, locked_until = null where id = ?").param(id).update();
    }

    /** Runs the task from ATTEMPTS threads released together; returns [first-factor failures, locked (423), other]. */
    private int[] fireInParallel(java.util.concurrent.Callable<Object> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(ATTEMPTS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < ATTEMPTS; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    task.call();
                    return 2;
                } catch (BadCredentialsException e) {
                    return 0;
                } catch (ApiException e) {
                    return e.getStatus().value() == 423 ? 1 : (e.getStatus().value() == 400 ? 0 : 2);
                }
            }));
        }
        start.countDown();
        AtomicInteger[] counts = {new AtomicInteger(), new AtomicInteger(), new AtomicInteger()};
        for (Future<Integer> f : results) {
            counts[f.get()].incrementAndGet();
        }
        pool.shutdown();
        return new int[]{counts[0].get(), counts[1].get(), counts[2].get()};
    }

    /** Parallel wrong passwords: at most 5 are checked, the rest get 423, and the lock is set. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void parallelWrongPasswordsLockTheAdminAfterFiveChecks() throws Exception {
        String email = jdbc.sql("select email from identity.users where role = 'ADMIN'").query(String.class).single();
        int[] r = fireInParallel(() -> authService.login(new LoginRequest(email, "Sai@12345"), null));
        assertThat(r[0]).isEqualTo(5);
        assertThat(r[1]).isEqualTo(ATTEMPTS - 5);
        assertThat(r[2]).isZero();
        assertThat(jdbc.sql("select locked_until > now() from identity.users where role = 'ADMIN'")
                .query(Boolean.class).single()).isTrue();
    }

    /** Parallel wrong 2FA codes share the same counter: at most 5 are checked, the rest get 423, and the lock is set. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void parallelWrongTwoFactorCodesLockTheAdminAfterFiveChecks() throws Exception {
        Long id = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        String email = jdbc.sql("select email from identity.users where id = ?").param(id).query(String.class).single();
        String secret = twoFactorService.startSetup(id).secret();
        twoFactorService.enable(id, Totp.code(secret, Instant.now()));
        String challenge = authService.login(new LoginRequest(email, "Admin@12345"), null).response().challengeToken();

        int[] r = fireInParallel(() -> twoFactorService.completeLogin(challenge, "000000", null));
        assertThat(r[0]).isEqualTo(5);
        assertThat(r[1]).isEqualTo(ATTEMPTS - 5);
        assertThat(r[2]).isZero();
        assertThat(jdbc.sql("select locked_until > now() from identity.users where id = ?").param(id)
                .query(Boolean.class).single()).isTrue();
    }
}
