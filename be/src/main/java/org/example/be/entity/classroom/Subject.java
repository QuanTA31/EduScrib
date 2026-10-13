package org.example.be.entity.classroom;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "classroom", name = "subjects")
public class Subject extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "subject_name", nullable = false, length = 100)
    private String subjectName;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
