package org.example.be.repository.classroom;

import org.example.be.entity.classroom.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SubjectRepository extends JpaRepository<Subject, Long> {

    /** Teacher's non-deleted subjects sorted by name. */
    List<Subject> findByTeacherIdAndDeletedAtIsNullOrderBySubjectName(Long teacherId);

    /** Teacher's subject by name, case-insensitive. */
    Optional<Subject> findFirstByTeacherIdAndSubjectNameIgnoreCaseAndDeletedAtIsNull(Long teacherId, String subjectName);
}
