package org.example.be.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.ZoneId;

@ConfigurationProperties(prefix = "eduscrib")
public record EduscribProperties(String timezone, String appUrl, Security security, Admin admin, Schedule schedule,
                                 DevData devData, Mail mail, Storage storage, Google google, Billing billing,
                                 Cleanup cleanup, Retention retention, Payos payos) {

    private static final String DEFAULT_PAYOS_API = "https://api-merchant.payos.vn";

    public record Security(String jwtSecret, int accessTokenMinutes, int refreshTokenDays) {
    }

    /**
     * forcePasswordChange: the admin must change the initial password at first login (disabled only in dev).
     * requireTwoFactor: the admin must enable 2FA before using the admin area (null = required; off only in dev/test).
     * resetPassword: out-of-app recovery — when set, the admin password is reset to it on startup (ADMIN_RESET_PASSWORD).
     */
    public record Admin(String email, String initialPassword, Boolean forcePasswordChange, Boolean requireTwoFactor,
                        String resetPassword) {
    }

    public record Schedule(int generationWeeksAhead) {
    }

    public record DevData(boolean enabled) {
    }

    /** enabled=false: emails are written to the outbox and the log only (no SMTP needed in dev). */
    public record Mail(boolean enabled, String from, String fromName) {
    }

    /** Local-disk storage root for uploaded files (materials, report templates, generated files). */
    public record Storage(String localRoot) {
    }

    /** Google Identity Services client id; blank = Google sign-in hidden. */
    public record Google(String clientId) {
    }

    /**
     * Bank account that receives teachers' subscription payments (VietQR) — environment fallback; the admin's account
     * in the database takes precedence (read through BillingAccountService, not directly).
     */
    public record Billing(String bankBin, String bankShortName, String accountNumber, String accountHolderName) {

        /** Whether the bank account for plan payments is configured (VietQR can be shown). */
        public boolean configured() {
            return bankBin != null && !bankBin.isBlank() && accountNumber != null && !accountNumber.isBlank();
        }
    }

    /** Inactive-account cleanup: flag after N months without login, warn, admin approves, purge later. */
    public record Cleanup(int inactiveMonths, int warningDays, int purgeAfterDays) {
    }

    /**
     * Data retention: in-app notifications and finished (sent/failed) emails are deleted after the given number of
     * days; refresh, password-reset and temporary-password tokens some days after they expire.
     */
    public record Retention(int notificationDays, int emailDays, int expiredTokenDays) {
    }

    /**
     * EduScrib's own PayOS account (plan payments). The three keys are an environment fallback; the admin's keys in the
     * database take precedence — read them through SystemPayosAccountService, never directly. webhookBaseUrl: public
     * base URL PayOS calls back (defaults to app-url); linkTtlHours: lifetime of payment links (default 24 h). Teachers'
     * own PayOS keys live in the database.
     */
    public record Payos(String clientId, String apiKey, String checksumKey, String apiBaseUrl, String webhookBaseUrl,
                        Integer linkTtlHours) {

        /** Whether all three system keys are set (plan payments via PayOS are offered). */
        public boolean configured() {
            return clientId != null && !clientId.isBlank() && apiKey != null && !apiKey.isBlank()
                    && checksumKey != null && !checksumKey.isBlank();
        }

        /** Lifetime of a payment link; 24 hours when not configured. */
        public Duration linkTtl() {
            return Duration.ofHours(linkTtlHours == null || linkTtlHours <= 0 ? 24 : linkTtlHours);
        }
    }

    /**
     * Whether the environment keys of EduScrib's PayOS account are set (null-safe) — environment fallback only; whether
     * PayOS is in effect is SystemPayosAccountService.configured().
     */
    public boolean payosConfigured() {
        return payos != null && payos.configured();
    }

    /** PayOS merchant API base URL without trailing slash. */
    public String payosApiBaseUrl() {
        String url = payos != null && payos.apiBaseUrl() != null && !payos.apiBaseUrl().isBlank() ? payos.apiBaseUrl() : DEFAULT_PAYOS_API;
        return stripSlash(url);
    }

    /** Public base URL used in PayOS webhook URLs (falls back to the app URL), without trailing slash. */
    public String payosWebhookBaseUrl() {
        String url = payos != null && payos.webhookBaseUrl() != null && !payos.webhookBaseUrl().isBlank()
                ? payos.webhookBaseUrl() : appUrl;
        return stripSlash(url);
    }

    /** Lifetime of PayOS payment links (24 h by default). */
    public Duration payosLinkTtl() {
        return payos != null ? payos.linkTtl() : Duration.ofHours(24);
    }

    /** Removes trailing slashes from a base URL. */
    private static String stripSlash(String url) {
        String value = url == null ? "" : url.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    /** Application time zone (Asia/Ho_Chi_Minh by default). */
    public ZoneId zoneId() {
        return ZoneId.of(timezone);
    }

    /** Whether Google sign-in is configured. */
    public boolean googleEnabled() {
        return google != null && google.clientId() != null && !google.clientId().isBlank();
    }
}
