package org.example.be.entity.grading;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;
import java.time.LocalDate;

/** "Điểm nhỏ": one score column inside a component; the teacher decides how many. */
@Getter
@Setter
@Entity
@Table(schema = "learning", name = "grade_items")
public class GradeItem extends BaseEntity {

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "component_id", nullable = false)
    private Long componentId;

    @Column(name = "item_name", nullable = false, length = 100)
    private String itemName;

    @Column(name = "assessed_on")
    private LocalDate assessedOn;

    /** Set when the scores were imported from an online test. */
    @Column(name = "source_test_id")
    private Long sourceTestId;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
