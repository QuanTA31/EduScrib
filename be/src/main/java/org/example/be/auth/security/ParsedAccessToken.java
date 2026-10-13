package org.example.be.auth.security;

/**
 * A verified access token: the principal plus the restrictions carried as claims.
 *
 * @param user                   the authenticated principal
 * @param passwordChangeRequired claim {@code pwd}: only auth endpoints are allowed until the password is changed
 * @param twoFactorSetupRequired claim {@code tfa}: the admin must enable 2FA before using the admin area
 */
public record ParsedAccessToken(AuthenticatedUser user, boolean passwordChangeRequired, boolean twoFactorSetupRequired) {

    /** True when the token may only reach the auth, public and notification endpoints. */
    public boolean restricted() {
        return passwordChangeRequired || twoFactorSetupRequired;
    }
}
