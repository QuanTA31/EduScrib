package org.example.be.auth.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.dto.AuthDtos.AuthResponse;
import org.example.be.auth.dto.AuthDtos.AuthResult;
import org.example.be.auth.dto.AuthDtos.AuthConfigResponse;
import org.example.be.auth.dto.AuthDtos.ChangePasswordRequest;
import org.example.be.auth.dto.AuthDtos.CompleteOnboardingRequest;
import org.example.be.auth.dto.AuthDtos.ForgotPasswordRequest;
import org.example.be.auth.dto.AuthDtos.GoogleLoginRequest;
import org.example.be.auth.dto.AuthDtos.ResetPasswordRequest;
import org.example.be.auth.dto.AuthDtos.TwoFactorCodeRequest;
import org.example.be.auth.dto.AuthDtos.TwoFactorEnabledResponse;
import org.example.be.auth.dto.AuthDtos.TwoFactorLoginRequest;
import org.example.be.auth.dto.AuthDtos.TwoFactorSetupResponse;
import org.example.be.auth.dto.AuthDtos.LoginRequest;
import org.example.be.auth.dto.AuthDtos.MeResponse;
import org.example.be.auth.dto.AuthDtos.RegisterStudentRequest;
import org.example.be.auth.dto.AuthDtos.RegisterTeacherRequest;
import org.example.be.auth.service.AuthService;
import org.example.be.auth.service.GoogleAuthService;
import org.example.be.auth.service.PasswordResetService;
import org.example.be.auth.service.TwoFactorService;
import org.example.be.config.EduscribProperties;
import org.example.be.auth.security.AuthenticatedUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    static final String REFRESH_COOKIE = "eduscrib_refresh";

    private final AuthService authService;
    private final GoogleAuthService googleAuthService;
    private final PasswordResetService passwordResetService;
    private final TwoFactorService twoFactorService;
    private final EduscribProperties properties;

    /** POST /api/v1/auth/register/teacher — public; registers a teacher with email + password and starts a session. */
    @PostMapping("/register/teacher")
    public AuthResponse registerTeacher(@Valid @RequestBody RegisterTeacherRequest request,
                                        @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                                        HttpServletResponse response) {
        return withCookie(authService.registerTeacher(request, userAgent), response);
    }

    /** POST /api/v1/auth/register/student — public; registers a student with username and/or email + password. */
    @PostMapping("/register/student")
    public AuthResponse registerStudent(@Valid @RequestBody RegisterStudentRequest request,
                                        @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                                        HttpServletResponse response) {
        return withCookie(authService.registerStudent(request, userAgent), response);
    }

    /**
     * POST /api/v1/auth/login — public; signs in by email or username; may return a 2FA challenge instead of a session.
     */
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request,
                              @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                              HttpServletResponse response) {
        return withCookie(authService.login(request, userAgent), response);
    }

    /**
     * GET /api/v1/auth/config — public; Google client id for the sign-in button (null when Google login is disabled).
     */
    @GetMapping("/config")
    public AuthConfigResponse config() {
        return new AuthConfigResponse(properties.googleEnabled() ? properties.google().clientId() : null);
    }

    /** POST /api/v1/auth/google — public; signs in or signs up with a Google ID token. */
    @PostMapping("/google")
    public AuthResponse google(@Valid @RequestBody GoogleLoginRequest request,
                               @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                               HttpServletResponse response) {
        return withCookie(googleAuthService.signIn(request, userAgent), response);
    }

    /**
     * POST /api/v1/auth/2fa/verify — public; completes a login with the 2FA challenge token and an authenticator or
     * recovery code.
     */
    @PostMapping("/2fa/verify")
    public AuthResponse verifyTwoFactor(@Valid @RequestBody TwoFactorLoginRequest request,
                                        @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                                        HttpServletResponse response) {
        return withCookie(twoFactorService.completeLogin(request.challengeToken(), request.code(), userAgent), response);
    }

    /** POST /api/v1/auth/2fa/setup — admin only; generates a new TOTP secret to scan. */
    @PostMapping("/2fa/setup")
    public TwoFactorSetupResponse startTwoFactorSetup() {
        return twoFactorService.startSetup(AuthenticatedUser.currentUserId());
    }

    /** POST /api/v1/auth/2fa/enable — admin only; turns 2FA on after verifying a code and returns recovery codes. */
    @PostMapping("/2fa/enable")
    public TwoFactorEnabledResponse enableTwoFactor(@Valid @RequestBody TwoFactorCodeRequest request) {
        return twoFactorService.enable(AuthenticatedUser.currentUserId(), request.code());
    }

    /** POST /api/v1/auth/2fa/disable — admin only; turns 2FA off after verifying a code. */
    @PostMapping("/2fa/disable")
    public void disableTwoFactor(@Valid @RequestBody TwoFactorCodeRequest request) {
        twoFactorService.disable(AuthenticatedUser.currentUserId(), request.code());
    }

    /**
     * POST /api/v1/auth/forgot-password — public; emails a reset link (always succeeds to avoid account enumeration).
     */
    @PostMapping("/forgot-password")
    public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        passwordResetService.requestReset(request.email());
    }

    /** POST /api/v1/auth/reset-password — public; sets a new password with a one-time reset token. */
    @PostMapping("/reset-password")
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        passwordResetService.resetPassword(request.token(), request.newPassword());
    }

    /** POST /api/v1/auth/onboarding — signed-in user; sets the display name after Google sign-up (/welcome). */
    @PostMapping("/onboarding")
    public MeResponse completeOnboarding(@Valid @RequestBody CompleteOnboardingRequest request) {
        return authService.completeOnboarding(AuthenticatedUser.currentUserId(), request.displayName());
    }

    /** POST /api/v1/auth/refresh — public; rotates the refresh-token cookie and returns a new access token. */
    @PostMapping("/refresh")
    public AuthResponse refresh(@CookieValue(value = REFRESH_COOKIE, required = false) String refreshToken,
                                @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                                HttpServletResponse response) {
        return withCookie(authService.refresh(refreshToken, userAgent), response);
    }

    /** POST /api/v1/auth/logout — public; revokes the refresh-token family and clears the cookie. */
    @PostMapping("/logout")
    public void logout(@CookieValue(value = REFRESH_COOKIE, required = false) String refreshToken,
                       HttpServletResponse response) {
        authService.logout(refreshToken);
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie("", Duration.ZERO).toString());
    }

    /** GET /api/v1/auth/me — signed-in user; current account info. */
    @GetMapping("/me")
    public MeResponse me() {
        return authService.me(AuthenticatedUser.currentUserId());
    }

    /**
     * POST /api/v1/auth/change-password — signed-in user; changes the password (current password not needed when a
     * change is forced).
     */
    @PostMapping("/change-password")
    public void changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(AuthenticatedUser.currentUserId(), request);
    }

    /** Puts the refresh token into an HttpOnly cookie when a session was started, then returns the body. */
    private AuthResponse withCookie(AuthResult result, HttpServletResponse response) {
        if (result.refreshToken() == null) {
            return result.response(); // 2FA step or Google sign-up form: no session yet
        }
        Duration maxAge = Duration.ofDays(properties.security().refreshTokenDays());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken(), maxAge).toString());
        return result.response();
    }

    /**
     * Builds the refresh-token cookie scoped to /api/v1/auth; marked Secure when the app is served over HTTPS
     * (eduscrib.app-url), so plain-http localhost dev keeps working.
     */
    private ResponseCookie refreshCookie(String value, Duration maxAge) {
        // FE calls the API through the Vite proxy (same origin), so SameSite=Strict works in dev.
        boolean https = properties.appUrl() != null && properties.appUrl().startsWith("https://");
        return ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(https)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build();
    }
}
