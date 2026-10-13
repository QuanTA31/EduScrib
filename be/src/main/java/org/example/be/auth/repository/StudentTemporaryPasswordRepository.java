package org.example.be.auth.repository;

import org.example.be.auth.entity.StudentTemporaryPassword;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StudentTemporaryPasswordRepository extends JpaRepository<StudentTemporaryPassword, Long> {

    /** The student's current temporary password that is neither used nor revoked. */
    Optional<StudentTemporaryPassword> findFirstByStudentUserIdAndUsedAtIsNullAndRevokedAtIsNull(Long studentUserId);
}
