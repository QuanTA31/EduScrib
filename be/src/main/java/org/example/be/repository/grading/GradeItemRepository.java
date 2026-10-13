package org.example.be.repository.grading;

import org.example.be.entity.grading.GradeItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface GradeItemRepository extends JpaRepository<GradeItem, Long> {

    /** Active score columns of the given components in display order. */
    List<GradeItem> findByComponentIdInAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(Collection<Long> componentIds);

    /** Active score columns of one component. */
    List<GradeItem> findByComponentIdAndDeletedAtIsNull(Long componentId);
}
