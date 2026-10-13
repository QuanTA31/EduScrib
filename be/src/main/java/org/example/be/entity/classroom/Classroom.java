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
import java.time.LocalDate;

/** A teacher's class ("classes" table; "Class" is reserved in Java). */
@Getter
@Setter
@Entity
@Table(schema = "classroom", name = "classes")
public class Classroom extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "subject_id")
    private Long subjectId;

    @Column(name = "class_name", nullable = false, length = 150)
    private String className;

    @Column(name = "grade_level", length = 50)
    private String gradeLevel;

    @Column(name = "internal_description", columnDefinition = "text")
    private String internalDescription;

    @Column(name = "public_description", columnDefinition = "text")
    private String publicDescription;

    private Integer capacity;

    @Column(name = "default_meeting_url", length = 500)
    private String defaultMeetingUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "class_status", nullable = false, length = 20)
    private ClassStatus classStatus = ClassStatus.ACTIVE;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(nullable = false, length = 50)
    private String timezone = "Asia/Ho_Chi_Minh";

    @Column(name = "is_listed_publicly", nullable = false)
    private boolean listedPublicly;

    @Column(name = "shows_fee_publicly", nullable = false)
    private boolean showsFeePublicly;

    @Column(name = "is_accepting_join_requests", nullable = false)
    private boolean acceptingJoinRequests = true;

    @Column(name = "sessions_generated_until")
    private LocalDate sessionsGeneratedUntil;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Room or place of the class, e.g. "Phòng 402 · Cơ sở 1". */
    @Column(length = 200)
    private String location;

    /** Current join code (readable alphabet, unique); rotating overwrites it, so an old code stops working. */
    @Column(name = "join_code", length = 12)
    private String joinCode;
}
