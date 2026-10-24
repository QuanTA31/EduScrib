package org.example.be.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Fail-closed startup guard: refuses to start when the configuration looks unsafe for a real deployment
 * (no active profile, a placeholder or too short JWT secret, or the dev profile combined with an https app URL).
 * Runs as a bean initializer so it fires before the runners that create the admin or seed data.
 */
@Component
@RequiredArgsConstructor
public class ProductionSafetyCheck {

    private static final int MIN_SECRET_BYTES = 32;
    private static final List<String> PLACEHOLDER_MARKERS = List.of("dev-only", "test-only", "ĐIỀN_", "DOI_TOI", "change-me");

    private final Environment environment;
    private final EduscribProperties properties;

    /**
     * Validates the configuration at startup.
     *
     * @throws IllegalStateException when the configuration is unsafe, which stops the application from starting
     */
    @PostConstruct
    public void verify() {
        boolean devActive = environment.acceptsProfiles(Profiles.of("dev"));
        boolean testActive = environment.acceptsProfiles(Profiles.of("test"));

        if (devActive && properties.appUrl() != null && properties.appUrl().toLowerCase().startsWith("https://")) {
            throw new IllegalStateException(
                    "Profile 'dev' must not be used with an https app-url; set SPRING_PROFILES_ACTIVE=prod for deployments.");
        }
        if (devActive || testActive) {
            return;
        }
        if (environment.getActiveProfiles().length == 0) {
            throw new IllegalStateException(
                    "No Spring profile is active. Set SPRING_PROFILES_ACTIVE=prod (or --spring.profiles.active=dev locally).");
        }
        String secret = properties.security() == null ? null : properties.security().jwtSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("eduscrib.security.jwt-secret must be at least " + MIN_SECRET_BYTES + " bytes.");
        }
        for (String marker : PLACEHOLDER_MARKERS) {
            if (secret.contains(marker)) {
                throw new IllegalStateException("eduscrib.security.jwt-secret still contains a placeholder value; set a random secret.");
            }
        }
    }
}
