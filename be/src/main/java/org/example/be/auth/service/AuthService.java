package org.example.be.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.dto.AuthDtos.AuthResponse;
import org.example.be.auth.dto.AuthDtos.AuthResult;
import org.example.be.auth.dto.AuthDtos.ChangePasswordRequest;
import org.example.be.auth.dto.AuthDtos.LoginRequest;
import org.example.be.auth.dto.AuthDtos.MeResponse;
import org.example.be.auth.dto.AuthDtos.RegisterStudentRequest;
import org.example.be.auth.dto.AuthDtos.RegisterTeacherRequest;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.RefreshToken;
import org.example.be.auth.entity.StudentTemporaryPassword;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.event.UserSignedInEvent;
import org.example.be.auth.repository.RefreshTokenRepository;
import org.example.be.auth.repository.UserExternalIdentityRepository;
import org.example.be.auth.repository.UserTwoFactorSettingsRepository;
import org.example.be.auth.repository.StudentTemporaryPasswordRepository;
import org.example.be.auth.repository.UserRepository;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.auth.security.JwtService;
import org.example.be.util.SecureTokens;
import org.example.be.util.Slugs;
import org.example.be.service.audit.AuditLogService;
import org.example.be.service.subscription.SubscriptionService;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final int MAX_FAILED_LOGINS = 5;
    private static final int LOCK_MINUTES = 15;
    private static final String INVALID_LOGIN = "Sai tên đăng nhập hoặc mật khẩu";

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final StudentTemporaryPasswordRepository temporaryPasswordRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final StudentRepository studentRepository;
    private final SubscriptionService subscriptionService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final EduscribProperties properties;
    private final UserTwoFactorSettingsRepository twoFactorRepository;
    private final UserExternalIdentityRepository externalIdentityRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogService auditLogService;

    /** Registers a teacher (unique email, password policy), creates the teacher profile and starts a session. */
    @Transactional
    public AuthResult registerTeacher(RegisterTeacherRequest request, String userAgent) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmailAndDeletedAtIsNull(email)) {
            throw ApiException.conflict("Email đã được sử dụng");
        }
        PasswordPolicy.validate(request.password());
        User user = createUser(UserRole.TEACHER, email, null, request.password());
        createTeacherProfile(user.getId(), request.fullName().trim());
        return issueTokens(user, userAgent, null);
    }

    /** Creates the teacher profile and assigns the default (free) plan. Also used by the dev data seeder. */
    @Transactional
    public TeacherProfile createTeacherProfile(Long userId, String fullName) {
        TeacherProfile profile = new TeacherProfile();
        profile.setUserId(userId);
        profile.setFullName(fullName);
        profile.setPublicSlug(uniqueSlug(fullName));
        // Assigned id => save() merges and returns the managed copy; flush because the plan insert below is plain SQL.
        TeacherProfile saved = teacherProfileRepository.saveAndFlush(profile);
        subscriptionService.assignDefaultPlan(userId);
        return saved;
    }

    /** Registers a student with a username and/or email, creates the student profile and starts a session. */
    @Transactional
    public AuthResult registerStudent(RegisterStudentRequest request, String userAgent) {
        String username = StringUtils.hasText(request.username()) ? request.username().trim() : null;
        String email = StringUtils.hasText(request.email()) ? normalizeEmail(request.email()) : null;
        if (username == null && email == null) {
            throw ApiException.badRequest("Vui lòng nhập tên đăng nhập hoặc email");
        }
        if (username != null && userRepository.existsByUsername(username)) {
            throw ApiException.conflict("Tên đăng nhập đã có người dùng");
        }
        if (email != null && userRepository.existsByEmailAndDeletedAtIsNull(email)) {
            throw ApiException.conflict("Email đã được sử dụng");
        }
        PasswordPolicy.validate(request.password());
        User user = createUser(UserRole.STUDENT, email, username, request.password());
        Student student = new Student();
        student.setUserId(user.getId());
        student.setDisplayName(request.displayName().trim());
        studentRepository.save(student);
        return issueTokens(user, userAgent, null);
    }

    /** Creates an ACTIVE user with a hashed password. */
    @Transactional
    public User createUser(UserRole role, String email, String username, String rawPassword) {
        User user = new User();
        user.setRole(role);
        user.setEmail(email);
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setAccountStatus(AccountStatus.ACTIVE);
        return userRepository.save(user);
    }

    /**
     * Password login by email or username: honours temporary lockout and locked/disabled accounts, accepts a
     * teacher-issued temporary password, locks for a while after too many failures (admin included), and returns a 2FA
     * challenge when enabled. A right password followed by a 2FA step does not clear the failure counter, so wrong
     * authenticator codes keep counting across re-logins.
     */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthResult login(LoginRequest request, String userAgent) {
        String identifier = request.identifier().trim().toLowerCase(Locale.ROOT);
        // Row lock: parallel wrong attempts must not read the same failed_login_count and overwrite each other
        Optional<User> found = identifier.contains("@")
                ? userRepository.findLockedByEmailAndDeletedAtIsNull(identifier)
                : userRepository.findLockedByUsername(identifier);
        User user = found.filter(u -> u.getDeletedAt() == null).orElseThrow(() -> new BadCredentialsException(INVALID_LOGIN));

        Instant now = Instant.now();
        requireNotTemporarilyLocked(user, now);
        if (user.getAccountStatus() == AccountStatus.LOCKED || user.getAccountStatus() == AccountStatus.DISABLED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản đã bị khoá, vui lòng liên hệ quản trị viên");
        }

        boolean passwordMatches = user.getPasswordHash() != null
                && passwordEncoder.matches(request.password(), user.getPasswordHash());
        if (!passwordMatches && !consumeTemporaryPassword(user, request.password(), now)) {
            registerFailedAttempt(user, now);
            throw new BadCredentialsException(INVALID_LOGIN);
        }
        if (twoFactorRepository.isEnabled(user.getId())) {
            // Password is right; the session starts only after the authenticator code (TwoFactorService).
            return new AuthResult(AuthResponse.twoFactor(jwtService.createTwoFactorChallenge(user.getId())), null);
        }
        return signIn(user, userAgent);
    }

    /**
     * Rejects a user still inside a temporary lockout window with 423 (shared by the password and 2FA steps).
     *
     * @throws ApiException 423 LOCKED while {@code lockedUntil} is in the future
     */
    public void requireNotTemporarilyLocked(User user, Instant now) {
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw new ApiException(HttpStatus.LOCKED, "Tài khoản tạm khoá do nhập sai nhiều lần, vui lòng thử lại sau "
                    + LOCK_MINUTES + " phút");
        }
    }

    /**
     * Counts one failed password or 2FA attempt; the fifth in a row locks the account (admin included) for
     * {@value #LOCK_MINUTES} minutes and restarts the count. The caller's transaction must not roll back on its error,
     * and must have loaded the user with a row lock ({@code UserRepository.findLocked...}) so concurrent attempts count.
     */
    public void registerFailedAttempt(User user, Instant now) {
        user.setFailedLoginCount(user.getFailedLoginCount() + 1);
        if (user.getFailedLoginCount() >= MAX_FAILED_LOGINS) {
            user.setLockedUntil(now.plus(LOCK_MINUTES, ChronoUnit.MINUTES));
            user.setFailedLoginCount(0);
        }
    }

    /** True when this user must use 2FA: the admin, unless {@code eduscrib.admin.require-two-factor} is false. */
    public boolean twoFactorMandatory(User user) {
        EduscribProperties.Admin admin = properties.admin();
        return user.getRole() == UserRole.ADMIN && (admin == null || !Boolean.FALSE.equals(admin.requireTwoFactor()));
    }

    /**
     * Starts a session for a fully verified user (password without 2FA, Google, or the 2FA step) and clears the
     * failed-attempt counter and lockout.
     */
    @Transactional
    public AuthResult signIn(User user, String userAgent) {
        if (user.getAccountStatus() == AccountStatus.LOCKED || user.getAccountStatus() == AccountStatus.DISABLED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản đã bị khoá, vui lòng liên hệ quản trị viên");
        }
        Instant now = Instant.now();
        user.setFailedLoginCount(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(now);
        user.setLastActivityAt(now);
        eventPublisher.publishEvent(new UserSignedInEvent(user.getId()));
        return issueTokens(user, userAgent, null);
    }

    /** Google sign-up of a student: the display name teachers see must be confirmed first. */
    @Transactional
    public MeResponse completeOnboarding(Long userId, String displayName) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("tài khoản"));
        if (user.getRole() == UserRole.STUDENT) {
            Student student = studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
            student.setDisplayName(displayName.trim());
        }
        if (user.getAccountStatus() == AccountStatus.PENDING_ONBOARDING) {
            user.setAccountStatus(AccountStatus.ACTIVE);
        }
        return toMe(user);
    }

    /** Revokes every session of the user (password reset, account deletion). */
    @Transactional
    public void revokeAllSessions(Long userId) {
        refreshTokenRepository.revokeAllForUser(userId, Instant.now());
    }

    /** A teacher-issued temporary password logs the student in once and forces a password change. */
    private boolean consumeTemporaryPassword(User user, String rawPassword, Instant now) {
        if (user.getRole() != UserRole.STUDENT) {
            return false;
        }
        Optional<StudentTemporaryPassword> temporary =
                temporaryPasswordRepository.findFirstByStudentUserIdAndUsedAtIsNullAndRevokedAtIsNull(user.getId());
        if (temporary.isEmpty() || temporary.get().getExpiresAt().isBefore(now)
                || !passwordEncoder.matches(rawPassword, temporary.get().getTemporaryPasswordHash())) {
            return false;
        }
        temporary.get().setUsedAt(now);
        user.setMustChangePassword(true);
        return true;
    }

    /**
     * Rotates a refresh token: a reused (already revoked) token revokes the whole family; otherwise issues a new token
     * in the same family.
     */
    @Transactional
    public AuthResult refresh(String rawRefreshToken, String userAgent) {
        if (!StringUtils.hasText(rawRefreshToken)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn");
        }
        RefreshToken token = refreshTokenRepository.findByTokenHash(SecureTokens.sha256Hex(rawRefreshToken))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn"));
        Instant now = Instant.now();
        if (token.getRevokedAt() != null) {
            // Reuse of a rotated token: revoke the whole chain (possible theft).
            refreshTokenRepository.revokeFamily(token.getTokenFamilyId(), now);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn");
        }
        if (token.getExpiresAt().isBefore(now)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn");
        }
        User user = userRepository.findById(token.getUserId())
                .filter(u -> u.getDeletedAt() == null && (u.getAccountStatus() == AccountStatus.ACTIVE
                        || u.getAccountStatus() == AccountStatus.PENDING_ONBOARDING))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn"));
        token.setRevokedAt(now);
        user.setLastActivityAt(now);
        AuthResult result = issueTokens(user, userAgent, token.getTokenFamilyId());
        refreshTokenRepository.findByTokenHash(SecureTokens.sha256Hex(result.refreshToken()))
                .ifPresent(next -> token.setReplacedByTokenId(next.getId()));
        return result;
    }

    /** Revokes the refresh-token family of the given cookie, if any. */
    @Transactional
    public void logout(String rawRefreshToken) {
        if (StringUtils.hasText(rawRefreshToken)) {
            refreshTokenRepository.findByTokenHash(SecureTokens.sha256Hex(rawRefreshToken))
                    .ifPresent(token -> refreshTokenRepository.revokeFamily(token.getTokenFamilyId(), Instant.now()));
        }
    }

    /** Changes the password; the current password is required unless the user must change it (temporary password). */
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("tài khoản"));
        if (!user.isMustChangePassword()) {
            if (request.currentPassword() == null || user.getPasswordHash() == null
                    || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
                throw ApiException.badRequest("Mật khẩu hiện tại không đúng");
            }
        }
        PasswordPolicy.validate(request.newPassword());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        if (user.getRole() == UserRole.ADMIN) {
            auditLogService.record(userId, null, "PASSWORD_CHANGED", "users", userId, null, java.util.Map.of());
        }
    }

    /** Current account info. */
    @Transactional(readOnly = true)
    public MeResponse me(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("tài khoản"));
        return toMe(user);
    }

    /**
     * Stores a new hashed refresh token (new or existing family) and builds the signed-in response with a fresh access
     * token carrying the pwd/tfa restriction claims when the password must change or the admin must set up 2FA.
     */
    private AuthResult issueTokens(User user, String userAgent, UUID familyId) {
        String rawRefresh = SecureTokens.randomUrlToken();
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUserId(user.getId());
        refreshToken.setTokenHash(SecureTokens.sha256Hex(rawRefresh));
        refreshToken.setTokenFamilyId(familyId != null ? familyId : UUID.randomUUID());
        refreshToken.setUserAgent(userAgent != null && userAgent.length() > 500 ? userAgent.substring(0, 500) : userAgent);
        refreshToken.setIssuedAt(Instant.now());
        refreshToken.setExpiresAt(Instant.now().plus(properties.security().refreshTokenDays(), ChronoUnit.DAYS));
        refreshTokenRepository.save(refreshToken);

        // Restriction claims are rebuilt from the DB on every issue/refresh, so a refresh after the fix lifts them.
        String accessToken = jwtService.createAccessToken(user.getId(), user.getRole(), user.isMustChangePassword(),
                twoFactorMandatory(user) && !twoFactorRepository.isEnabled(user.getId()));
        return new AuthResult(AuthResponse.signedIn(accessToken, jwtService.accessTokenSeconds(), toMe(user)), rawRefresh);
    }

    /** Builds the account DTO: display name per role, teacher slug, onboarding/2FA (enabled, mandatory)/Google flags. */
    public MeResponse toMe(User user) {
        String displayName;
        String slug = null;
        switch (user.getRole()) {
            case TEACHER -> {
                TeacherProfile profile = teacherProfileRepository.findById(user.getId()).orElse(null);
                displayName = profile != null ? profile.getFullName() : user.getEmail();
                slug = profile != null ? profile.getPublicSlug() : null;
            }
            case STUDENT -> displayName = studentRepository.findByUserId(user.getId())
                    .map(Student::getDisplayName).orElse(user.getUsername());
            default -> displayName = "Quản trị viên";
        }
        return new MeResponse(user.getId(), user.getRole(), displayName, user.getEmail(), user.getUsername(),
                user.isMustChangePassword(), slug,
                user.getRole() == UserRole.STUDENT && user.getAccountStatus() == AccountStatus.PENDING_ONBOARDING,
                twoFactorRepository.isEnabled(user.getId()),
                externalIdentityRepository.existsByUserIdAndProvider(user.getId(), "GOOGLE"),
                twoFactorMandatory(user));
    }

    /** Unique public slug derived from a Vietnamese name, adding -2, -3... when taken. */
    public String uniqueSlug(String fullName) {
        String base = Slugs.fromVietnamese(fullName);
        String slug = base;
        int suffix = 2;
        while (teacherProfileRepository.existsByPublicSlug(slug)) {
            slug = base + "-" + suffix++;
        }
        return slug;
    }

    /** Trims and lower-cases an email. */
    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
