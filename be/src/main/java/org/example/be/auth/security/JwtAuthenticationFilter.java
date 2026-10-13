package org.example.be.auth.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** Paths a restricted token (claim pwd/tfa) may still reach: sign-in flow, 2FA setup, password change, bell. */
    private static final List<String> ALLOWED_WHEN_RESTRICTED =
            List.of("/api/v1/auth/", "/api/v1/public/", "/api/v1/notifications");

    private static final String PASSWORD_CHANGE_BODY = problem("Vui lòng đổi mật khẩu trước khi tiếp tục",
            "PASSWORD_CHANGE_REQUIRED");
    private static final String TWO_FACTOR_SETUP_BODY = problem(
            "Vui lòng bật xác thực 2 lớp trước khi dùng trang quản trị", "TWO_FACTOR_SETUP_REQUIRED");

    private final JwtService jwtService;

    /**
     * Authenticates the request from a valid Bearer access token; invalid tokens leave the request anonymous. A token
     * carrying the pwd/tfa restriction gets a 403 problem (with {@code code}) outside the allowed paths, password change
     * first.
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            Optional<ParsedAccessToken> parsed = jwtService.parseAccess(header.substring(7));
            if (parsed.isPresent()) {
                ParsedAccessToken token = parsed.get();
                if (token.restricted() && !isAllowedWhenRestricted(request)) {
                    writeForbidden(response, token.passwordChangeRequired() ? PASSWORD_CHANGE_BODY : TWO_FACTOR_SETUP_BODY);
                    return;
                }
                AuthenticatedUser user = token.user();
                var authentication = new UsernamePasswordAuthenticationToken(user, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        chain.doFilter(request, response);
    }

    /**
     * True when the request path (without the context path) is one a restricted token may reach. The raw URI is safe to
     * prefix-match because this filter runs inside Spring Security's FilterChainProxy, after StrictHttpFirewall has
     * rejected non-normalized paths ("..", "//", encoded "/" or ";"), so "/api/v1/auth/../admin" never gets here. (The
     * bean's automatic servlet registration runs later and is skipped by OncePerRequestFilter's "already filtered" mark.)
     */
    private static boolean isAllowedWhenRestricted(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return ALLOWED_WHEN_RESTRICTED.stream().anyMatch(path::startsWith);
    }

    /** Writes the 403 problem+json body directly (the request never reaches the controllers). */
    private static void writeForbidden(HttpServletResponse response, String body) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE + ";charset=UTF-8");
        response.getWriter().write(body);
    }

    /** Builds a constant RFC 9457 body; detail and code are fixed strings (no user input, no escaping needed). */
    private static String problem(String detail, String code) {
        return "{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,\"detail\":\"" + detail
                + "\",\"code\":\"" + code + "\"}";
    }
}
