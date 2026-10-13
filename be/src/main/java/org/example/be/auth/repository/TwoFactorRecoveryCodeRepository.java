package org.example.be.auth.repository;

import org.example.be.auth.entity.TwoFactorRecoveryCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TwoFactorRecoveryCodeRepository extends JpaRepository<TwoFactorRecoveryCode, Long> {

    /** Unused 2FA recovery codes of the user. */
    List<TwoFactorRecoveryCode> findByUserIdAndUsedAtIsNull(Long userId);

    /** Deletes all recovery codes of the user. */
    @Modifying
    @Query("delete from TwoFactorRecoveryCode c where c.userId = :userId")
    int deleteByUserId(Long userId);
}
