package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

/** One attempt by a logged-in student or by a typed name (link + passcode). */
@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "test_attempts")
public class TestAttempt extends BaseEntity {

    /** GRADED = submitted and auto-graded; SUBMITTED is legacy (no manual grading any more). */
    public enum Status { IN_PROGRESS, SUBMITTED, GRADED, EXPIRED }

    @Column(name = "test_id", nullable = false)
    private Long testId;

    @Column(name = "share_link_id")
    private Long shareLinkId;

    @Column(name = "student_id")
    private Long studentId;

    @Column(name = "taker_name", nullable = false, length = 100)
    private String takerName;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "attempt_token_hash", nullable = false, length = 64, unique = true)
    private String attemptTokenHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "attempt_status", nullable = false, length = 20)
    private Status attemptStatus = Status.IN_PROGRESS;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "deadline_at")
    private Instant deadlineAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "automatic_score", precision = 8, scale = 2)
    private BigDecimal automaticScore;

    @Column(name = "total_score", precision = 8, scale = 2)
    private BigDecimal totalScore;

    /** Teacher links an anonymous (typed-name) attempt to a student of the class. */
    @Column(name = "matched_student_id")
    private Long matchedStudentId;

    @Column(name = "matched_by_user_id")
    private Long matchedByUserId;

    /** The signed-in student, or the student a link attempt was matched to; null when anonymous. */
    public Long effectiveStudentId() {
        return studentId != null ? studentId : matchedStudentId;
    }
}
