package org.example.be.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.be.auth.entity.UserRole;

/** Request/response records of the auth feature. */
public final class AuthDtos {

    /** Holder of nested DTO records; not instantiable. */
    private AuthDtos() {
    }

    public record RegisterTeacherRequest(
            @NotBlank(message = "Vui lòng nhập họ tên") @Size(max = 150) String fullName,
            @NotBlank(message = "Vui lòng nhập email") @Email(message = "Email không hợp lệ") String email,
            @NotBlank @Size(min = 8, max = 128, message = "Mật khẩu tối thiểu 8 ký tự") String password) {
    }

    public record RegisterStudentRequest(
            @NotBlank(message = "Vui lòng nhập tên hiển thị") @Size(max = 100) String displayName,
            @Pattern(regexp = "^[a-z0-9._]{4,30}$",
                    message = "Tên đăng nhập 4–30 ký tự, chỉ gồm chữ thường, số, dấu chấm, gạch dưới") String username,
            @Email(message = "Email không hợp lệ") String email,
            @NotBlank @Size(min = 8, max = 128, message = "Mật khẩu tối thiểu 8 ký tự") String password) {
    }

    public record LoginRequest(
            @NotBlank(message = "Vui lòng nhập email hoặc tên đăng nhập") String identifier,
            @NotBlank(message = "Vui lòng nhập mật khẩu") String password) {
    }

    public record ChangePasswordRequest(
            String currentPassword,
            @NotBlank @Size(min = 8, max = 128, message = "Mật khẩu tối thiểu 8 ký tự") String newPassword) {
    }

    /** Current password typed again to confirm a sensitive action (admin payment settings). */
    public record PasswordConfirmationRequest(
            @NotBlank(message = "Nhập mật khẩu để xác nhận") @Size(max = 200) String currentPassword) {
    }

    /**
     * needsDisplayName: a student who signed up with Google must confirm the name teachers will see.
     * twoFactorMandatory: the admin must keep 2FA on (and set it up before using the admin area).
     */
    public record MeResponse(Long id, UserRole role, String displayName, String email, String username,
                             boolean mustChangePassword, String publicSlug, boolean needsDisplayName,
                             boolean twoFactorEnabled, boolean googleLinked, boolean twoFactorMandatory) {
    }

    /**
     * Normal sign-in: accessToken + user. Two-factor step: twoFactorRequired + challengeToken.
     * Google sign-in without an account: signUpRequired + the Google name/email to prefill the form.
     */
    public record AuthResponse(String accessToken, int expiresInSeconds, MeResponse user, boolean twoFactorRequired,
                               String challengeToken, boolean signUpRequired, String googleEmail, String googleName) {

        /** Response for a completed sign-in. */
        public static AuthResponse signedIn(String accessToken, int expiresInSeconds, MeResponse user) {
            return new AuthResponse(accessToken, expiresInSeconds, user, false, null, false, null, null);
        }

        /** Response asking the client for the 2FA code. */
        public static AuthResponse twoFactor(String challengeToken) {
            return new AuthResponse(null, 0, null, true, challengeToken, false, null, null);
        }

        /** Response asking the client to finish Google sign-up (choose role / name). */
        public static AuthResponse signUp(String email, String name) {
            return new AuthResponse(null, 0, null, false, null, true, email, name);
        }
    }

    public record AuthConfigResponse(String googleClientId) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Vui lòng nhập email") @Email(message = "Email không hợp lệ") String email) {
    }

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 128, message = "Mật khẩu tối thiểu 8 ký tự") String newPassword) {
    }

    /** role is needed only when the Google account has no EduScrib account yet (sign-up). */
    public record GoogleLoginRequest(@NotBlank String credential, UserRole role,
                                     @Size(max = 150) String fullName) {
    }

    public record TwoFactorLoginRequest(@NotBlank String challengeToken,
                                        @NotBlank(message = "Nhập mã xác thực") String code) {
    }

    public record TwoFactorSetupResponse(String secret, String otpauthUri) {
    }

    public record TwoFactorCodeRequest(@NotBlank(message = "Nhập mã xác thực") String code) {
    }

    public record TwoFactorEnabledResponse(java.util.List<String> recoveryCodes) {
    }

    public record CompleteOnboardingRequest(
            @NotBlank(message = "Vui lòng nhập tên hiển thị") @Size(max = 100) String displayName) {
    }

    /** Internal result: response body + the raw refresh token to put in the HttpOnly cookie. */
    public record AuthResult(AuthResponse response, String refreshToken) {
    }
}
