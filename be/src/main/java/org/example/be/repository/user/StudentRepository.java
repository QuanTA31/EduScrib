package org.example.be.repository.user;

import org.example.be.entity.user.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {

    /** Student profile linked to the given login account. */
    Optional<Student> findByUserId(Long userId);
}
