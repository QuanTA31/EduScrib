package org.example.be.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.entity.User;
import org.example.be.auth.repository.UserRepository;
import org.example.be.exception.ApiException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;

/**
 * Re-checks the caller's password before a sensitive action (e.g. the admin's payment settings), so a leaked access
 * token alone is not enough. Wrong passwords count toward the shared failed-login counter (5 → 15-minute lockout).
 */
@Component
@RequiredArgsConstructor
public class PasswordConfirmation {

    private final UserRepository userRepository;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactions;

    /**
     * Verifies {@code rawPassword} against the user's password. Call it first and outside any transaction: the check
     * runs in its own transaction (row-locked user) whose callback returns the outcome instead of throwing, so a wrong
     * attempt is committed to the counter before the 400 is raised. A right password does not clear the counter (only
     * a full sign-in does).
     *
     * @throws ApiException 400 "Mật khẩu không đúng" for a wrong password; 423 while temporarily locked; 404 for an
     *                      unknown user
     */
    public void require(Long userId, String rawPassword) {
        Boolean ok = transactions.execute(tx -> {
            User user = userRepository.findLockedById(userId).orElseThrow(() -> ApiException.notFound("tài khoản"));
            Instant now = Instant.now();
            authService.requireNotTemporarilyLocked(user, now);
            if (rawPassword != null && user.getPasswordHash() != null
                    && passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
                return true;
            }
            authService.registerFailedAttempt(user, now);
            return false;
        });
        if (!Boolean.TRUE.equals(ok)) {
            throw ApiException.badRequest("Mật khẩu không đúng");
        }
    }
}
