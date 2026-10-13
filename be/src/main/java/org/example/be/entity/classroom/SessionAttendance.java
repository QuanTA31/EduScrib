package org.example.be.entity.classroom;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "classroom", name = "session_attendances")
public class SessionAttendance extends BaseEntity {

    public enum Status { PRESENT, LATE, ABSENT_EXCUSED, ABSENT_UNEXCUSED }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "attendance_status", nullable = false, length = 30)
    private Status attendanceStatus;

    @Column(length = 500)
    private String note;

    @Column(name = "marked_at", nullable = false)
    private Instant markedAt;

    @Column(name = "marked_by_user_id", nullable = false)
    private Long markedByUserId;
}
