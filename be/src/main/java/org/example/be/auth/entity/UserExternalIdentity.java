package org.example.be.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/** Google sign-in link; keyed by Google's stable "sub", never by the email. */
@Getter
@Setter
@Entity
@Table(schema = "identity", name = "user_external_identities")
public class UserExternalIdentity extends BaseEntity {

    public static final String GOOGLE = "GOOGLE";

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 20)
    private String provider = GOOGLE;

    @Column(name = "provider_subject", nullable = false)
    private String providerSubject;

    @Column(name = "provider_email", length = 254)
    private String providerEmail;

    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt = Instant.now();

    @Column(name = "last_used_at")
    private Instant lastUsedAt;
}
