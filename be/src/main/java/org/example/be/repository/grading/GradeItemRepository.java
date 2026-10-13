package org.example.be.repository.grading;

import org.example.be.entity.grading.GradeItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public interface GradeItemRepository extends JpaRepository<GradeItem, Long> {

    /** Active score columns of the given components in display order. */
    List<GradeItem> findByComponentIdInAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(Collection<Long> componentIds);

    /** Active score columns of one component. */
    List<GradeItem> findByComponentIdAndDeletedAtIsNull(Long componentId);

    /** Active columns of a class that hold the exported scores of a test, newest first (older data may hold duplicates). */
    @Query("""
            select gi from GradeItem gi
            where gi.classId = :classId and gi.sourceTestId = :testId and gi.deletedAt is null
              and exists (select 1 from GradeComponent gc where gc.id = gi.componentId and gc.deletedAt is null)
            order by gi.id desc
            """)
    List<GradeItem> findExported(Long classId, Long testId);

    /** Ids among the given tests that currently have an active exported gradebook column. */
    @Query("select distinct gi.sourceTestId from GradeItem gi where gi.sourceTestId in :testIds and gi.deletedAt is null")
    Set<Long> findExportedTestIds(Collection<Long> testIds);
}
