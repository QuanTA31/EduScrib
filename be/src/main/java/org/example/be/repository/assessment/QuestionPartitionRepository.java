package org.example.be.repository.assessment;

import org.example.be.entity.assessment.QuestionPartition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface QuestionPartitionRepository extends JpaRepository<QuestionPartition, Long> {

    /** Teacher's active partitions in display order, then by name. */
    List<QuestionPartition> findByTeacherIdAndDeletedAtIsNullOrderByDisplayOrderAscNameAsc(Long teacherId);

    /** Partition by id scoped to the owning teacher (tenant check). */
    Optional<QuestionPartition> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);
}
