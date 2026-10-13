package org.example.be.repository.assessment;

import org.example.be.entity.assessment.TestAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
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

    /** Counts anonymous attempts of a test under the same name (case-insensitive), for the attempt limit. */
    @Query("select count(a) from TestAttempt a where a.testId = :testId and lower(a.takerName) = lower(:name) and a.studentId is null")
    long countByTestAndName(Long testId, String name);

    /** Anonymous in-progress attempts of a test under the same name (case-insensitive), newest first, for resuming by link. */
    @Query("select a from TestAttempt a where a.testId = :testId and lower(a.takerName) = lower(:name) and a.studentId is null "
            + "and a.attemptStatus = org.example.be.entity.assessment.TestAttempt.Status.IN_PROGRESS order by a.startedAt desc")
    List<TestAttempt> findInProgressByTestAndName(Long testId, String name);

    /** Counts a signed-in student's attempts of a test. */
    long countByTestIdAndStudentId(Long testId, Long studentId);

    /** Attempts made by the student or matched to the student. */
    @Query("select a from TestAttempt a where a.studentId = :studentId or a.matchedStudentId = :studentId")
    List<TestAttempt> findForStudent(Long studentId);

    /**
     * In-progress attempts whose deadline has passed (auto-submit job), at most {@code limit}, locked for this
     * transaction; rows locked by another app instance (or by the taker submitting right now) are skipped.
     */
    @Query(value = """
            select * from assessment.test_attempts
            where attempt_status = 'IN_PROGRESS' and deadline_at < :now
            order by deadline_at
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<TestAttempt> lockOverdueInProgress(Instant now, int limit);
}
