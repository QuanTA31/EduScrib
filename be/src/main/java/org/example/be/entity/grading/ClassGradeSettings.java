package org.example.be.entity.grading;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "learning", name = "class_grade_settings")
public class ClassGradeSettings {

    @Id
    @Column(name = "class_id")
    private Long classId;

    @Column(name = "is_final_grade_published", nullable = false)
    private boolean finalGradePublished;

    @Column(name = "final_grade_published_at")
    private Instant finalGradePublishedAt;

    /** Decimals of the final grade (0–2). */
    @Column(name = "decimal_places", nullable = false)
    private short decimalPlaces = 2;

    /** Minimum final grade to pass; null = not used. */
    @Column(name = "passing_score", precision = 4, scale = 2)
    private BigDecimal passingScore;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Sets both timestamps when the settings are first saved. */
    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    /** Refreshes the update timestamp on every change. */
    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
