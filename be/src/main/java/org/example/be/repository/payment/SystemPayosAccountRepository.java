package org.example.be.repository.payment;

import jakarta.persistence.LockModeType;
import org.example.be.entity.payment.SystemPayosAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface SystemPayosAccountRepository extends JpaRepository<SystemPayosAccount, Long> {

    /** The active system PayOS account (at most one, enforced by a partial unique index). */
    Optional<SystemPayosAccount> findFirstByRetiredAtIsNull();

    /** The active system PayOS account, row-locked (connect/disconnect must not run concurrently on it). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from SystemPayosAccount a where a.retiredAt is null")
    Optional<SystemPayosAccount> findLockedActive();
}
