package org.example.be.auth.repository;

import org.example.be.auth.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /** Refresh token by the SHA-256 hash of the cookie value. */
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Revokes every active token of a rotation family (logout or detected token reuse). */
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.tokenFamilyId = :familyId and t.revokedAt is null")
    int revokeFamily(UUID familyId, Instant now);

    /** Revokes every active refresh token of the user (sign out everywhere). */
    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
    int revokeAllForUser(Long userId, Instant now);
}
