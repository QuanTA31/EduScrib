package org.example.be.repository.assessment;

import org.example.be.entity.assessment.TestAttempt;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TestAttemptRepository extends JpaRepository<TestAttempt, Long> {

    /** Attempt by the SHA-256 hash of its access token. */
    Optional<TestAttempt> findByAttemptTokenHash(String attemptTokenHash);

    /** Attempts of a test, newest first. */
    List<TestAttempt> findByTestIdOrderByStartedAtDesc(Long testId);

    /** Attempts of several tests. */
    List<TestAttempt> findByTestIdIn(Collection<Long> testIds);

    /**
     * Counts the attempts that use up the limit of one taker: anonymous attempts under the same normalized name
     * (case-insensitive; the stored name is normalized again in SQL so legacy NFD / zero-width rows still match) and, when
     * {@code studentId} is not null, every attempt made by or matched to that student. {@code name} must already be
     * lower-cased by {@code AttemptAutoMatcher.normalizeName}. The SQL name expression (here and in
     * {@link #findInProgressByTestAndName}) must stay in sync with {@code AttemptAutoMatcher.cleanName}: NFC, drop
     * invisible format characters, map Unicode spaces to one space, trim.
     */
    @Query(value = """
            select count(*) from learning.test_attempts a
            where a.test_id = :testId
              and ((a.student_id is null and lower(btrim(regexp_replace(regexp_replace(normalize(a.taker_name, NFC),
                       '[\\u00AD\\u061C\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]', '', 'g'),
                       '[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]+', ' ', 'g'))) = lower(:name))
                   or (cast(:studentId as bigint) is not null
                       and (a.student_id = cast(:studentId as bigint)
                            or (a.student_id is null and a.matched_student_id = cast(:studentId as bigint)))))
            """, nativeQuery = true)
    long countByTestAndName(Long testId, String name, Long studentId);

    /** Anonymous in-progress attempts of a test under the same normalized name, newest first, for resuming by link. */
    @Query(value = """
            select * from learning.test_attempts a
            where a.test_id = :testId and a.student_id is null and a.attempt_status = 'IN_PROGRESS'
              and lower(btrim(regexp_replace(regexp_replace(normalize(a.taker_name, NFC),
                    '[\\u00AD\\u061C\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]', '', 'g'),
                    '[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000]+', ' ', 'g'))) = lower(:name)
            order by a.started_at desc
            """, nativeQuery = true)
    List<TestAttempt> findInProgressByTestAndName(Long testId, String name);

    /** Counts a student's attempts of a test: made while signed in, or link attempts matched to the student. */
    @Query("select count(a) from TestAttempt a where a.testId = :testId "
            + "and (a.studentId = :studentId or (a.studentId is null and a.matchedStudentId = :studentId))")
    long countByTestIdAndStudentId(Long testId, Long studentId);

    /** Locks the in-progress attempts of a test for this transaction (used when the test is closed or deleted). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from TestAttempt a where a.testId = :testId "
            + "and a.attemptStatus = org.example.be.entity.assessment.TestAttempt.Status.IN_PROGRESS order by a.id")
    List<TestAttempt> lockInProgressByTestId(Long testId);

    /** Attempt by token hash, locked for this transaction so a save cannot interleave with closing or submitting. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from TestAttempt a where a.attemptTokenHash = :attemptTokenHash")
    Optional<TestAttempt> findLockedByAttemptTokenHash(String attemptTokenHash);

    /** Whether any attempt of the test is still being taken. */
    boolean existsByTestIdAndAttemptStatus(Long testId, TestAttempt.Status attemptStatus);

    /** Attempts made by the student or matched to the student. */
    @Query("select a from TestAttempt a where a.studentId = :studentId or a.matchedStudentId = :studentId")
    List<TestAttempt> findForStudent(Long studentId);

    /**
     * In-progress attempts whose deadline has passed (auto-submit job), at most {@code limit}, locked for this
     * transaction; rows locked by another app instance (or by the taker submitting right now) are skipped.
     */
    @Query(value = """
            select * from learning.test_attempts
            where attempt_status = 'IN_PROGRESS' and deadline_at < :now
            order by deadline_at
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<TestAttempt> lockOverdueInProgress(Instant now, int limit);
}
