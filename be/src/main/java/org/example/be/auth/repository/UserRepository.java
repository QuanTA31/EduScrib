package org.example.be.auth.repository;

import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    /** Non-deleted user by (lower-case) email. */
    Optional<User> findByEmailAndDeletedAtIsNull(String email);

    /** User by username, including deleted ones (usernames are never reused). */
    Optional<User> findByUsername(String username);

    /** Whether a non-deleted user has this email. */
    boolean existsByEmailAndDeletedAtIsNull(String email);

    /** Whether the username was ever taken. */
    boolean existsByUsername(String username);

    /** Whether any user has the role (used to seed the single admin). */
    boolean existsByRole(UserRole role);

    /** Counts non-deleted users with the role. */
    long countByRoleAndDeletedAtIsNull(UserRole role);

    /** First non-deleted user with the role (the single admin). */
    Optional<User> findFirstByRoleAndDeletedAtIsNull(UserRole role);

    /**
     * Non-deleted user by (lower-case) email, row-locked (SELECT ... FOR UPDATE) so concurrent sign-in attempts update
     * the failed-attempt counter one after another. Must be the first load of this user in the transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findLockedByEmailAndDeletedAtIsNull(String email);

    /** User by username, row-locked for the failed-attempt counter (see {@link #findLockedByEmailAndDeletedAtIsNull}). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findLockedByUsername(String username);

    /** User by id, row-locked for the failed-attempt counter of the 2FA step. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findLockedById(Long id);
}
