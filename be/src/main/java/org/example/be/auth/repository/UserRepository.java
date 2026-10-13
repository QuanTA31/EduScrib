package org.example.be.auth.repository;

import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
