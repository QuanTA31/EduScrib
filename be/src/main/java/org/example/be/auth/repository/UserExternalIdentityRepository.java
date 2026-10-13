package org.example.be.auth.repository;

import org.example.be.auth.entity.UserExternalIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserExternalIdentityRepository extends JpaRepository<UserExternalIdentity, Long> {

    /** External identity by provider and the provider's subject id (Google {@code sub}). */
    Optional<UserExternalIdentity> findByProviderAndProviderSubject(String provider, String providerSubject);

    /** Whether the user already linked an identity of this provider. */
    boolean existsByUserIdAndProvider(Long userId, String provider);
}
