package org.example.be.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.dto.AuthDtos.AuthResult;
import org.example.be.auth.dto.AuthDtos.TwoFactorEnabledResponse;
import org.example.be.auth.dto.AuthDtos.TwoFactorSetupResponse;
import org.example.be.auth.entity.TwoFactorRecoveryCode;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.entity.UserTwoFactorSettings;
import org.example.be.auth.repository.TwoFactorRecoveryCodeRepository;
import org.example.be.auth.repository.UserRepository;
import org.example.be.auth.repository.UserTwoFactorSettingsRepository;
import org.example.be.service.audit.AuditLogService;
import org.example.be.exception.ApiException;
import org.example.be.auth.security.JwtService;
import org.example.be.auth.security.SecretCipher;
import org.example.be.auth.security.Totp;
import org.example.be.util.SecureTokens;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

/** Authenticator-app (TOTP) second step for the admin account, with one-time recovery codes. */
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    private static final int RECOVERY_CODES = 8;

    private final UserRepository userRepository;
    private final UserTwoFactorSettingsRepository settingsRepository;
    private final TwoFactorRecoveryCodeRepository recoveryCodeRepository;
    private final SecretCipher cipher;
    private final JwtService jwtService;
    private final AuthService authService;
    private final AuditLogService auditLogService;

    /** Step 1: a new secret to scan (replaces an unconfirmed one). */
    @Transactional
    public TwoFactorSetupResponse startSetup(Long userId) {
        User user = requireAdmin(userId);
        UserTwoFactorSettings settings = settingsRepository.findById(userId).orElseGet(() -> {
            UserTwoFactorSettings created = new UserTwoFactorSettings();
            created.setUserId(userId);
            return created;
        });
        if (settings.getEnabledAt() != null) {
            throw ApiException.badRequest("Xác thực 2 lớp đã bật");
        }
        String secret = Totp.newSecret();
        settings.setSecretEncrypted(cipher.encrypt(secret));
        settingsRepository.save(settings);
        return new TwoFactorSetupResponse(secret, Totp.otpauthUri("EduScrib", user.getEmail(), secret));
    }

    /** Step 2: confirm with the first code; returns recovery codes (shown once). */
    @Transactional
    public TwoFactorEnabledResponse enable(Long userId, String code) {
        requireAdmin(userId);
        UserTwoFactorSettings settings = settingsRepository.findById(userId)
                .orElseThrow(() -> ApiException.badRequest("Hãy bắt đầu thiết lập trước"));
        if (settings.getEnabledAt() != null) {
            throw ApiException.badRequest("Xác thực 2 lớp đã bật");
        }
        OptionalLong step = Totp.verify(cipher.decrypt(settings.getSecretEncrypted()), code.trim(), null, Instant.now());
        if (step.isEmpty()) {
            throw ApiException.badRequest("Mã xác thực không đúng");
        }
        settings.setEnabledAt(Instant.now());
        settings.setLastUsedTimeStep(step.getAsLong());
        recoveryCodeRepository.deleteByUserId(userId);
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            String raw = SecureTokens.readableCode(5) + "-" + SecureTokens.readableCode(5);
            codes.add(raw);
            TwoFactorRecoveryCode recovery = new TwoFactorRecoveryCode();
            recovery.setUserId(userId);
            recovery.setCodeHash(SecureTokens.sha256Hex(raw));
            recoveryCodeRepository.save(recovery);
        }
        auditLogService.record(userId, null, "TWO_FACTOR_ENABLED", "users", userId, null, Map.of());
        return new TwoFactorEnabledResponse(codes);
    }

    /**
     * Turns off the admin's 2FA after a valid code and deletes the recovery codes (audited); refused (400) while 2FA is
     * mandatory for the admin ({@code eduscrib.admin.require-two-factor}).
     */
    @Transactional
    public void disable(Long userId, String code) {
        User user = requireAdmin(userId);
        if (authService.twoFactorMandatory(user)) {
            throw ApiException.badRequest("Hệ thống bắt buộc xác thực 2 lớp cho tài khoản quản trị, không thể tắt");
        }
        UserTwoFactorSettings settings = settingsRepository.findById(userId)
                .filter(s -> s.getEnabledAt() != null)
                .orElseThrow(() -> ApiException.badRequest("Xác thực 2 lớp chưa bật"));
        if (!checkCode(settings, code)) {
            throw ApiException.badRequest("Mã xác thực không đúng");
        }
        settingsRepository.delete(settings);
        recoveryCodeRepository.deleteByUserId(userId);
        auditLogService.record(userId, null, "TWO_FACTOR_DISABLED", "users", userId, null, Map.of());
    }

    /**
     * Login step 2: authenticator code or a recovery code. Wrong codes share the password failure counter (5 in a row
     * lock the account for 15 minutes, 423 while locked); the counter is persisted because ApiException does not roll
     * back. A right code signs in and clears the counter.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public AuthResult completeLogin(String challengeToken, String code, String userAgent) {
        Long userId = jwtService.parseTwoFactorChallenge(challengeToken)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Phiên xác thực đã hết hạn, vui lòng đăng nhập lại"));
        UserTwoFactorSettings settings = settingsRepository.findById(userId).filter(s -> s.getEnabledAt() != null)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Phiên xác thực không hợp lệ"));
        // Row lock: parallel wrong codes must not overwrite each other's failed_login_count
        User user = userRepository.findLockedById(userId)
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Phiên xác thực không hợp lệ"));
        Instant now = Instant.now();
        authService.requireNotTemporarilyLocked(user, now);
        if (!checkCode(settings, code)) {
            authService.registerFailedAttempt(user, now);
            throw ApiException.badRequest("Mã xác thực không đúng");
        }
        return authService.signIn(user, userAgent);
    }

    /** Checks a 6-digit TOTP code (rejecting a reused time step) or consumes a matching recovery code. */
    private boolean checkCode(UserTwoFactorSettings settings, String code) {
        String value = code == null ? "" : code.trim().toUpperCase();
        if (value.matches("\\d{6}")) {
            OptionalLong step = Totp.verify(cipher.decrypt(settings.getSecretEncrypted()), value,
                    settings.getLastUsedTimeStep(), Instant.now());
            step.ifPresent(settings::setLastUsedTimeStep);
            return step.isPresent();
        }
        String hash = SecureTokens.sha256Hex(value);
        return recoveryCodeRepository.findByUserIdAndUsedAtIsNull(settings.getUserId()).stream()
                .filter(c -> c.getCodeHash().equals(hash))
                .findFirst()
                .map(c -> {
                    c.setUsedAt(Instant.now());
                    return true;
                })
                .orElse(false);
    }

    /** Loads the user and rejects non-admin accounts (2FA is admin-only for now). */
    private User requireAdmin(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("tài khoản"));
        if (user.getRole() != UserRole.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Xác thực 2 lớp hiện chỉ dành cho tài khoản quản trị");
        }
        return user;
    }
}
