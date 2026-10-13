package org.example.be.service.administration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.RefreshTokenRepository;
import org.example.be.auth.repository.UserRepository;
import org.example.be.auth.service.PasswordPolicy;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.service.audit.AuditLogService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;

/**
 * Creates the single system admin on first start from configuration (env vars in production), and resets its password
 * from ADMIN_RESET_PASSWORD (out-of-app recovery — the admin cannot reset by email).
 * The database itself guarantees there is only one admin and that it cannot be deleted.
 */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EduscribProperties properties;
    private final RefreshTokenRepository refreshTokenRepository;
    private final AuditLogService auditLogService;

    /**
     * On startup, creates the single admin account from ADMIN_EMAIL / ADMIN_INITIAL_PASSWORD when no admin exists yet
     * (password change forced by default); when the admin exists and ADMIN_RESET_PASSWORD is set, resets its password.
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        EduscribProperties.Admin admin = properties.admin();
        if (userRepository.existsByRole(UserRole.ADMIN)) {
            if (admin != null && StringUtils.hasText(admin.resetPassword())) {
                resetAdminPassword(admin.resetPassword());
            }
            return;
        }
        if (admin == null || !StringUtils.hasText(admin.email()) || !StringUtils.hasText(admin.initialPassword())) {
            log.warn("No admin account yet: set ADMIN_EMAIL and ADMIN_INITIAL_PASSWORD to create it");
            return;
        }
        User user = new User();
        user.setRole(UserRole.ADMIN);
        user.setEmail(admin.email().trim().toLowerCase(Locale.ROOT));
        user.setEmailVerifiedAt(Instant.now());
        user.setPasswordHash(passwordEncoder.encode(admin.initialPassword()));
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setMustChangePassword(!Boolean.FALSE.equals(admin.forcePasswordChange()));
        userRepository.save(user);
        log.info("Created the system admin account {}", user.getEmail());
    }

    /**
     * Out-of-app recovery: sets the admin password to {@code rawPassword} (policy-checked), forces a change at next
     * login, clears the lockout, signs out every session and writes the PASSWORD_RESET_BY_SERVER audit entry. Does
     * nothing when the password already matches, so a variable left in place does not reset again on every start; a
     * password failing the policy is skipped with an error log (startup continues, the value is never logged).
     * 2FA is left untouched (recovery codes cover a lost phone).
     */
    @Transactional
    public void resetAdminPassword(String rawPassword) {
        User user = userRepository.findFirstByRoleAndDeletedAtIsNull(UserRole.ADMIN).orElse(null);
        if (user == null) {
            log.warn("ADMIN_RESET_PASSWORD is set but there is no admin account");
            return;
        }
        if (user.getPasswordHash() != null && passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            return;
        }
        try {
            PasswordPolicy.validate(rawPassword);
        } catch (ApiException ex) {
            // Never block startup over a weak recovery password; never log the value itself
            log.error("ADMIN_RESET_PASSWORD không đạt chính sách mật khẩu — bỏ qua ({})", ex.getMessage());
            return;
        }
        Instant now = Instant.now();
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setMustChangePassword(true);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        refreshTokenRepository.revokeAllForUser(user.getId(), now);
        auditLogService.record(user.getId(), null, "PASSWORD_RESET_BY_SERVER", "users", user.getId(), null, Map.of());
        log.warn("Admin password was reset from ADMIN_RESET_PASSWORD — remove the variable now");
    }
}
