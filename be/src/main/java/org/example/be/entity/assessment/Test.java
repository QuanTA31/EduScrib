package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.JoinColumn;
import org.example.be.entity.BaseEntity;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "tests")
public class Test extends BaseEntity {

    public enum Status { DRAFT, PUBLISHED, CLOSED }

    /** What the taker sees after submitting. */
    public enum ResultVisibility { HIDDEN, SCORE_ONLY, SCORE_AND_ANSWERS, AFTER_CLOSE }

    /** Which attempt counts when a taker has several: the best one or the latest one. */
    public enum ScorePolicy { HIGHEST, LATEST }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    /** Optional: students of this class see the test in their portal. */
    @Column(name = "class_id")
    private Long classId;

    @Column(name = "test_title", nullable = false, length = 200)
    private String testTitle;

    @Column(name = "test_description", columnDefinition = "text")
    private String testDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "test_status", nullable = false, length = 20)
    private Status testStatus = Status.DRAFT;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Column(name = "opens_at")
    private Instant opensAt;

    @Column(name = "closes_at")
    private Instant closesAt;

    /** true = only logged-in students of the class; false = also by link + passcode + typed name. */
    @Column(name = "requires_login", nullable = false)
    private boolean requiresLogin;

    @Column(name = "max_attempts_per_taker", nullable = false)
    private int maxAttemptsPerTaker = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "result_visibility", nullable = false, length = 30)
    private ResultVisibility resultVisibility = ResultVisibility.SCORE_ONLY;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Each attempt sees the questions in its own order. */
    @Column(name = "shuffle_questions", nullable = false)
    private boolean shuffleQuestions;

    /** Each attempt sees the choices of a question in its own order. */
    @Column(name = "shuffle_choices", nullable = false)
    private boolean shuffleChoices;

    @Enumerated(EnumType.STRING)
    @Column(name = "score_policy", nullable = false, length = 10)
    private ScorePolicy scorePolicy = ScorePolicy.HIGHEST;

    /** All classes the test is given to (always contains {@link #classId} when set). */
    @ElementCollection
    @CollectionTable(schema = "assessment", name = "test_class_assignments", joinColumns = @JoinColumn(name = "test_id"))
    @Column(name = "class_id")
    private Set<Long> classIds = new LinkedHashSet<>();

    /** Whether the test is published and inside its open/close window at the given time. */
    public boolean isOpenAt(Instant now) {
        return testStatus == Status.PUBLISHED && (opensAt == null || !opensAt.isAfter(now))
                && (closesAt == null || closesAt.isAfter(now));
    }
}
