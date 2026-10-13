package org.example.be.auth.repository;

import org.example.be.auth.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    /** Reset token by the SHA-256 hash of the emailed token. */
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /** Counts reset tokens issued to the user after the given time (rate limit). */
    long countByUserIdAndCreatedAtAfter(Long userId, Instant after);

    /** Marks every unused reset token of the user as used. */
    @Modifying(flushAutomatically = true)
    @Query("update PasswordResetToken t set t.usedAt = :now where t.userId = :userId and t.usedAt is null")
    int invalidateAll(Long userId, Instant now);
}
