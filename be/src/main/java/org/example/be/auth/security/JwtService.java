package org.example.be.auth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.example.be.auth.entity.UserRole;
import org.example.be.config.EduscribProperties;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Optional;

@Service
public class JwtService {

    private static final String TWO_FACTOR_PURPOSE = "2fa";
    private static final String PASSWORD_CHANGE_CLAIM = "pwd";
    private static final String TWO_FACTOR_SETUP_CLAIM = "tfa";

    private final SecretKey key;
    private final int accessTokenMinutes;

    /** Creates the HS256 key; the configured secret must be at least 32 characters. */
    public JwtService(EduscribProperties properties) {
        String secret = properties.security().jwtSecret();
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("eduscrib.security.jwt-secret must be set (>= 32 characters)");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenMinutes = properties.security().accessTokenMinutes();
    }

    /** Signs a short-lived, unrestricted access token with the user id and role (also used by test helpers). */
    public String createAccessToken(Long userId, UserRole role) {
        return createAccessToken(userId, role, false, false);
    }

    /**
     * Signs a short-lived access token with the user id and role; the {@code pwd} / {@code tfa} claims (added only when
     * true) make {@link JwtAuthenticationFilter} block everything but the auth endpoints until the password is changed
     * or the admin has enabled 2FA.
     */
    public String createAccessToken(Long userId, UserRole role, boolean passwordChangeRequired,
                                    boolean twoFactorSetupRequired) {
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .setSubject(userId.toString())
                .claim("role", role.name());
        if (passwordChangeRequired) {
            builder.claim(PASSWORD_CHANGE_CLAIM, true);
        }
        if (twoFactorSetupRequired) {
            builder.claim(TWO_FACTOR_SETUP_CLAIM, true);
        }
        return builder
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(now.plus(accessTokenMinutes, ChronoUnit.MINUTES)))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /** Short-lived token proving the password step passed; only accepted by the 2FA endpoint. */
    public String createTwoFactorChallenge(Long userId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .setSubject(userId.toString())
                .claim("purpose", TWO_FACTOR_PURPOSE)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(now.plus(5, ChronoUnit.MINUTES)))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /** User id from a valid 2FA challenge token; empty for any other token. */
    public Optional<Long> parseTwoFactorChallenge(String token) {
        try {
            Claims claims = Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token).getBody();
            return TWO_FACTOR_PURPOSE.equals(claims.get("purpose", String.class))
                    ? Optional.of(Long.valueOf(claims.getSubject())) : Optional.empty();
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    /** Principal from a valid access token; challenge tokens are rejected. */
    public Optional<AuthenticatedUser> parseAccessToken(String token) {
        return parseAccess(token).map(ParsedAccessToken::user);
    }

    /** Principal plus the {@code pwd} / {@code tfa} restrictions from a valid access token; challenge tokens are rejected. */
    public Optional<ParsedAccessToken> parseAccess(String token) {
        try {
            Claims claims = Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token).getBody();
            if (claims.get("purpose") != null) {
                return Optional.empty(); // challenge tokens are never access tokens
            }
            AuthenticatedUser user = new AuthenticatedUser(Long.valueOf(claims.getSubject()),
                    UserRole.valueOf(claims.get("role", String.class)));
            return Optional.of(new ParsedAccessToken(user,
                    Boolean.TRUE.equals(claims.get(PASSWORD_CHANGE_CLAIM, Boolean.class)),
                    Boolean.TRUE.equals(claims.get(TWO_FACTOR_SETUP_CLAIM, Boolean.class))));
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    /** Access token lifetime in seconds. */
    public int accessTokenSeconds() {
        return accessTokenMinutes * 60;
    }
}
