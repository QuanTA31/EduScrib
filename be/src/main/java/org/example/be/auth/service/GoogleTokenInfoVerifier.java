package org.example.be.auth.service;

import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Checks the ID token with Google's tokeninfo endpoint (signature, expiry) and then the audience/issuer here.
 * No extra library; one HTTPS call per sign-in.
 */
@Slf4j
@Component
public class GoogleTokenInfoVerifier implements GoogleTokenVerifier {

    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

    private final EduscribProperties properties;
    private final RestClient restClient = RestClient.create("https://oauth2.googleapis.com");

    /** Creates the verifier; Google's tokeninfo endpoint is called only when Google login is configured. */
    public GoogleTokenInfoVerifier(EduscribProperties properties) {
        this.properties = properties;
    }

    /**
     * Validates an ID token via Google's tokeninfo endpoint (audience, issuer, expiry); empty when invalid or disabled.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Optional<GoogleIdentity> verify(String idToken) {
        if (!properties.googleEnabled()) {
            return Optional.empty();
        }
        try {
            Map<String, Object> info = restClient.get()
                    .uri(uri -> uri.path("/tokeninfo").queryParam("id_token", idToken).build())
                    .retrieve().body(Map.class);
            if (info == null || !properties.google().clientId().equals(info.get("aud"))
                    || !ISSUERS.contains(String.valueOf(info.get("iss")))
                    || Long.parseLong(String.valueOf(info.get("exp"))) < Instant.now().getEpochSecond()) {
                return Optional.empty();
            }
            return Optional.of(new GoogleIdentity(String.valueOf(info.get("sub")), (String) info.get("email"),
                    "true".equals(String.valueOf(info.get("email_verified"))), (String) info.get("name")));
        } catch (RestClientException | NumberFormatException e) {
            log.info("Google token rejected: {}", e.getMessage());
            return Optional.empty();
        }
    }
}
