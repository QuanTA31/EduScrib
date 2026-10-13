package org.example.be.auth.service;

import java.util.Optional;

/** Verifies a Google Identity Services ID token (the "credential" the browser receives). */
public interface GoogleTokenVerifier {

    record GoogleIdentity(String subject, String email, boolean emailVerified, String name) {
    }

    /** Verifies a Google ID token and returns the identity, or empty when invalid. */
    Optional<GoogleIdentity> verify(String idToken);
}
