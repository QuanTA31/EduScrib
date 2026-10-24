package org.example.be;

import org.example.be.config.EduscribProperties;
import org.example.be.config.ProductionSafetyCheck;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit tests for the fail-closed startup guard; no Spring context and no database. */
class ProductionSafetyCheckTest {

    private static final String RANDOM_SECRET = "k7Qp2mZ9xLr4VbN8sT1wY6hJ3cF5gD0aE7uI9oP2";

    /** Builds the properties with only the security and app-url values used by the guard. */
    private static EduscribProperties properties(String jwtSecret, String appUrl) {
        return new EduscribProperties("Asia/Ho_Chi_Minh", appUrl,
                new EduscribProperties.Security(jwtSecret, 15, 7),
                null, null, null, null, null, null, null, null, null, null);
    }

    /** Runs the guard against the given environment and properties. */
    private static ProductionSafetyCheck check(MockEnvironment env, EduscribProperties props) {
        return new ProductionSafetyCheck(env, props);
    }

    /** Without any active profile the application must refuse to start. */
    @Test
    void rejectsWhenNoProfileActive() {
        MockEnvironment env = new MockEnvironment();
        ProductionSafetyCheck guard = check(env, properties(RANDOM_SECRET, "http://localhost:8080"));

        assertThatThrownBy(guard::verify)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No Spring profile is active");
    }

    /** The dev placeholder secret ("dev-only") is refused outside the dev and test profiles. */
    @Test
    void rejectsDevPlaceholderSecretOutsideDev() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        String devSecret = "dev-only-change-me-dev-only-secret-value-123456";
        ProductionSafetyCheck guard = check(env, properties(devSecret, "https://eduscrib.example.com"));

        assertThatThrownBy(guard::verify)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("placeholder");
    }

    /** The example placeholder ("DOI_TOI") in application.example.yml is refused outside dev/test. */
    @Test
    void rejectsExamplePlaceholderSecret() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        String exampleSecret = "DOI_TOI_DOI_TOI_DOI_TOI_DOI_TOI_DOI_TOI_DOI_TOI_12345";
        ProductionSafetyCheck guard = check(env, properties(exampleSecret, "https://eduscrib.example.com"));

        assertThatThrownBy(guard::verify)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("placeholder");
    }

    /** A random secret of at least 32 bytes under the prod profile passes the guard. */
    @Test
    void acceptsRandomSecretInProd() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        ProductionSafetyCheck guard = check(env, properties(RANDOM_SECRET, "https://eduscrib.example.com"));

        assertThatCode(guard::verify).doesNotThrowAnyException();
    }

    /** A secret shorter than 32 bytes is refused in prod even when it has no placeholder marker. */
    @Test
    void rejectsShortSecretInProd() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        ProductionSafetyCheck guard = check(env, properties("short-secret-123", "https://eduscrib.example.com"));

        assertThatThrownBy(guard::verify)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32 bytes");
    }

    /** With the dev profile active, the dev placeholder secret and a plain http app-url are accepted. */
    @Test
    void allowsDevSecretWhenDevProfileActive() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("dev");
        String devSecret = "dev-only-change-me-dev-only-secret-value-123456";
        ProductionSafetyCheck guard = check(env, properties(devSecret, "http://localhost:5173"));

        assertThatCode(guard::verify).doesNotThrowAnyException();
    }

    /** The dev profile combined with an https app-url is refused, so dev cannot run as a public deployment. */
    @Test
    void rejectsHttpsAppUrlWithDevProfile() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("dev");
        ProductionSafetyCheck guard = check(env, properties(RANDOM_SECRET, "https://eduscrib.example.com"));

        assertThatThrownBy(guard::verify)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("https app-url");
    }
}
