package org.example.be.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.entity.PasswordResetToken;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.PasswordResetTokenRepository;
import org.example.be.auth.repository.UserRepository;
import org.example.be.exception.ApiException;
import org.example.be.util.SecureTokens;
import org.example.be.service.notification.EmailService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * "Forgot password" by email for teachers and students who have an email (Google/email accounts).
 * Username-only students ask their teacher for a temporary password instead.
 */
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private static final int TOKEN_MINUTES = 60;
    private static final int MAX_REQUESTS_PER_HOUR = 3;
    private static final String INVALID_LINK = "Liên kết đặt lại mật khẩu không hợp lệ hoặc đã hết hạn";

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final EmailService emailService;
    private final AuthService authService;
    private final PasswordEncoder passwordEncoder;

    /**
     * Always succeeds from the caller's view so the endpoint does not reveal which emails exist. The admin never gets a
     * reset email: its password is recovered outside the app (ADMIN_RESET_PASSWORD, see AdminBootstrap).
     */
    @Transactional
    public void requestReset(String email) {
        User user = userRepository.findByEmailAndDeletedAtIsNull(email.trim().toLowerCase(Locale.ROOT)).orElse(null);
        Instant now = Instant.now();
        if (user == null || user.getRole() == UserRole.ADMIN || tokenRepository.countByUserIdAndCreatedAtAfter(user.getId(), now.minus(1, ChronoUnit.HOURS))
                >= MAX_REQUESTS_PER_HOUR) {
            return;
        }
        String raw = SecureTokens.randomUrlToken();
        PasswordResetToken token = new PasswordResetToken();
        token.setUserId(user.getId());
        token.setTokenHash(SecureTokens.sha256Hex(raw));
        token.setExpiresAt(now.plus(TOKEN_MINUTES, ChronoUnit.MINUTES));
        tokenRepository.save(token);
        emailService.queue(user.getEmail(), user.getId(), "PASSWORD_RESET", "Đặt lại mật khẩu EduScrib",
                "Đặt lại mật khẩu", "Đặt mật khẩu mới", "/reset-password?token=" + raw,
                "Bạn (hoặc ai đó) vừa yêu cầu đặt lại mật khẩu cho tài khoản EduScrib gắn với email này.",
                "Liên kết có hiệu lực trong " + TOKEN_MINUTES + " phút và chỉ dùng được một lần.",
                "Nếu bạn không yêu cầu, hãy bỏ qua email này; mật khẩu hiện tại vẫn giữ nguyên.");
    }

    /**
     * Sets a new password with a valid one-time token, clears lockout, marks the email verified, invalidates other
     * tokens and signs out all sessions. A token of the admin (issued before admin email reset was disabled) is
     * rejected with the same message as an invalid link.
     */
    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordResetToken token = tokenRepository.findByTokenHash(SecureTokens.sha256Hex(rawToken))
                .filter(t -> t.getUsedAt() == null && t.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.badRequest(INVALID_LINK));
        User user = userRepository.findById(token.getUserId())
                .filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.badRequest("Tài khoản không còn tồn tại"));
        if (user.getRole() == UserRole.ADMIN) {
            throw ApiException.badRequest(INVALID_LINK);
        }
        PasswordPolicy.validate(newPassword);
        Instant now = Instant.now();
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        if (user.getEmailVerifiedAt() == null) {
            user.setEmailVerifiedAt(now); // the link proves the user owns this mailbox
        }
        token.setUsedAt(now);
        tokenRepository.invalidateAll(user.getId(), now);
        authService.revokeAllSessions(user.getId());
    }
}
