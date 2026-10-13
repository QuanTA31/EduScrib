package org.example.be.service.administration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.config.EduscribProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Locale;

/**
 * Creates the single system admin on first start from configuration (env vars in production).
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

    /**
     * On startup, creates the single admin account from ADMIN_EMAIL / ADMIN_INITIAL_PASSWORD when no admin exists yet
     * (password change forced by default).
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRole(UserRole.ADMIN)) {
            return;
        }
        EduscribProperties.Admin admin = properties.admin();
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
}
