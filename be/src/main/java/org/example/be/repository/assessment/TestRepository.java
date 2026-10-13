package org.example.be.repository.assessment;

import org.example.be.entity.assessment.Test;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TestRepository extends JpaRepository<Test, Long> {

    /** Teacher's active tests, newest first. */
    List<Test> findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long teacherId);

    /** Test by id scoped to the owning teacher (tenant check). */
    Optional<Test> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** Active tests given to any of the classes (through test_class_assignments) with the given statuses, newest first. */
    @Query("""
            select distinct t from Test t join t.classIds c
            where c in :classIds and t.testStatus in :statuses and t.deletedAt is null
            order by t.createdAt desc
            """)
    List<Test> findAssignedToClasses(Collection<Long> classIds, Collection<Test.Status> statuses);
}
