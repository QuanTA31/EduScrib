package org.example.be.auth.service;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.dto.AuthDtos.AuthResponse;
import org.example.be.auth.dto.AuthDtos.AuthResult;
import org.example.be.auth.dto.AuthDtos.GoogleLoginRequest;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserExternalIdentity;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserExternalIdentityRepository;
import org.example.be.auth.repository.UserRepository;
import org.example.be.auth.service.GoogleTokenVerifier.GoogleIdentity;
import org.example.be.exception.ApiException;
import org.example.be.entity.user.Student;
import org.example.be.repository.user.StudentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

/**
 * Google sign-in for teachers and students (never the admin).
 * Existing Google link → sign in; same verified email → link and sign in; otherwise sign up with the chosen role.
 * A student who signs up with Google must confirm the display name teachers will see (PENDING_ONBOARDING).
 */
@Service
@RequiredArgsConstructor
public class GoogleAuthService {

    private final GoogleTokenVerifier verifier;
    private final UserRepository userRepository;
    private final UserExternalIdentityRepository identityRepository;
    private final StudentRepository studentRepository;
    private final AuthService authService;

    /**
     * Signs in with a verified Google ID token: uses the linked account, else links an existing account with the same
     * email (never the admin), else asks for the role and creates a new account (students start in onboarding).
     */
    @Transactional
    public AuthResult signIn(GoogleLoginRequest request, String userAgent) {
        GoogleIdentity google = verifier.verify(request.credential())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Không xác thực được tài khoản Google"));
        if (google.email() == null || !google.emailVerified()) {
            throw ApiException.badRequest("Email Google chưa được xác minh");
        }
        String email = google.email().toLowerCase(Locale.ROOT);
        Instant now = Instant.now();

        Optional<UserExternalIdentity> linked = identityRepository.findByProviderAndProviderSubject(
                UserExternalIdentity.GOOGLE, google.subject());
        if (linked.isPresent()) {
            linked.get().setLastUsedAt(now);
            User user = userRepository.findById(linked.get().getUserId()).filter(u -> u.getDeletedAt() == null)
                    .orElseThrow(() -> ApiException.badRequest("Tài khoản đã bị xoá"));
            return authService.signIn(user, userAgent);
        }

        Optional<User> sameEmail = userRepository.findByEmailAndDeletedAtIsNull(email);
        if (sameEmail.isPresent()) {
            User user = sameEmail.get();
            if (user.getRole() == UserRole.ADMIN) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản quản trị chỉ đăng nhập bằng mật khẩu");
            }
            link(user.getId(), google, now);
            if (user.getEmailVerifiedAt() == null) {
                user.setEmailVerifiedAt(now);
            }
            return authService.signIn(user, userAgent);
        }

        if (request.role() == null) {
            return new AuthResult(AuthResponse.signUp(email, google.name()), null);
        }
        if (request.role() == UserRole.ADMIN) {
            throw ApiException.badRequest("Vai trò không hợp lệ");
        }
        User user = new User();
        user.setRole(request.role());
        user.setEmail(email);
        user.setEmailVerifiedAt(now);
        user.setAccountStatus(request.role() == UserRole.STUDENT ? AccountStatus.PENDING_ONBOARDING : AccountStatus.ACTIVE);
        userRepository.save(user);
        String name = firstNonBlank(request.fullName(), google.name(), email.substring(0, email.indexOf('@')));
        if (request.role() == UserRole.TEACHER) {
            authService.createTeacherProfile(user.getId(), name);
        } else {
            Student student = new Student();
            student.setUserId(user.getId());
            student.setDisplayName(name.length() > 100 ? name.substring(0, 100) : name);
            studentRepository.save(student);
        }
        link(user.getId(), google, now);
        return authService.signIn(user, userAgent);
    }

    /** Links the Google identity to the user; one Google identity per account. */
    private void link(Long userId, GoogleIdentity google, Instant now) {
        if (identityRepository.existsByUserIdAndProvider(userId, UserExternalIdentity.GOOGLE)) {
            throw ApiException.conflict("Tài khoản này đã liên kết với một tài khoản Google khác");
        }
        UserExternalIdentity identity = new UserExternalIdentity();
        identity.setUserId(userId);
        identity.setProviderSubject(google.subject());
        identity.setProviderEmail(google.email());
        identity.setLinkedAt(now);
        identity.setLastUsedAt(now);
        identityRepository.save(identity);
    }

    /** First non-blank value, trimmed, or a generic name. */
    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "Người dùng";
    }
}
