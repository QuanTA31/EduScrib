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
@Table(schema = "classroom", name = "class_sessions")
public class ClassSession extends BaseEntity {

    public enum Type { REGULAR, EXTRA, MAKEUP }

    public enum Status { SCHEDULED, COMPLETED, CANCELLED }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "weekly_schedule_id")
    private Long weeklyScheduleId;

    @Enumerated(EnumType.STRING)
    @Column(name = "session_type", nullable = false, length = 20)
    private Type sessionType = Type.REGULAR;

    @Column(name = "makeup_for_session_id")
    private Long makeupForSessionId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "session_status", nullable = false, length = 20)
    private Status sessionStatus = Status.SCHEDULED;

    @Column(name = "meeting_url", length = 500)
    private String meetingUrl;

    @Column(name = "lesson_topic", length = 300)
    private String lessonTopic;

    @Column(name = "teacher_note", columnDefinition = "text")
    private String teacherNote;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** True when the session was cancelled because the class was paused/ended; such sessions are restored on re-open. */
    @Column(name = "cancelled_by_class_status", nullable = false)
    private boolean cancelledByClassStatus;

    /** Original start of a weekly-slot session moved to another time; null when never moved. */
    @Column(name = "rescheduled_from")
    private Instant rescheduledFrom;

    /** Room of this session; null means the class location. */
    @Column(length = 200)
    private String location;
}
