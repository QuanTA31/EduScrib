package org.example.be.repository.classroom;

import org.example.be.entity.classroom.ClassJoinCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ClassJoinCodeRepository extends JpaRepository<ClassJoinCode, Long> {

    /** The active join code of a class, if any. */
    Optional<ClassJoinCode> findByClassIdAndActiveTrue(Long classId);

    /** Active join codes of the given classes (batch loading for lists). */
    java.util.List<ClassJoinCode> findByClassIdInAndActiveTrue(java.util.Collection<Long> classIds);

    /** Looks up an active join code entered by a student. */
    Optional<ClassJoinCode> findByJoinCodeAndActiveTrue(String joinCode);

    /** Whether a code was ever issued (active or not), used to keep codes unique. */
    boolean existsByJoinCode(String joinCode);
}
