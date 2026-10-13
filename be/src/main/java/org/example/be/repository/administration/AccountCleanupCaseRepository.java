package org.example.be.repository.administration;

import org.example.be.entity.administration.AccountCleanupCase;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AccountCleanupCaseRepository extends JpaRepository<AccountCleanupCase, Long> {

    /** Cases with the given statuses, most recently flagged first. */
    List<AccountCleanupCase> findByCleanupStatusInOrderByFlaggedAtDesc(Collection<AccountCleanupCase.Status> statuses);

    /** Cases with one status. */
    List<AccountCleanupCase> findByCleanupStatus(AccountCleanupCase.Status status);

    /** The user's case in one of the given statuses, if any. */
    Optional<AccountCleanupCase> findFirstByUserIdAndCleanupStatusIn(Long userId, Collection<AccountCleanupCase.Status> statuses);
}
