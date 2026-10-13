package org.example.be.repository.grading;

import org.example.be.entity.grading.GradeItemScore;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GradeItemScoreRepository extends JpaRepository<GradeItemScore, Long> {

    /** Scores recorded in the given columns. */
    List<GradeItemScore> findByGradeItemIdIn(Collection<Long> gradeItemIds);

    /** The score of one enrollment in one column. */
    Optional<GradeItemScore> findByGradeItemIdAndEnrollmentId(Long gradeItemId, Long enrollmentId);
}
