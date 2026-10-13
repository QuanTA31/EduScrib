package org.example.be.entity.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

/** A degree, certificate or work experience shown on the teacher's public page. */
@Getter
@Setter
@Entity
@Table(schema = "identity", name = "teacher_experiences")
public class TeacherExperience extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 200)
    private String organization;

    @Column(name = "start_year")
    private Short startYear;

    /** Null = still ongoing. */
    @Column(name = "end_year")
    private Short endYear;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;
}
