package org.example.be.repository.classroom;

import org.example.be.entity.classroom.SessionAttendance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SessionAttendanceRepository extends JpaRepository<SessionAttendance, Long> {

    /** Attendance marks of one session. */
    List<SessionAttendance> findBySessionId(Long sessionId);

    /** Attendance marks of several sessions. */
    List<SessionAttendance> findBySessionIdIn(Collection<Long> sessionIds);

    /** The attendance mark of one enrollment in one session. */
    Optional<SessionAttendance> findBySessionIdAndEnrollmentId(Long sessionId, Long enrollmentId);

    /** Whether any attendance was recorded for the session. */
    boolean existsBySessionId(Long sessionId);

    /** Attendance of one enrollment for sessions that started in [from, to). */
    @Query("""
            select a from SessionAttendance a, ClassSession s
            where a.sessionId = s.id and a.enrollmentId = :enrollmentId
              and s.deletedAt is null
              and s.sessionStatus <> org.example.be.entity.classroom.ClassSession.Status.CANCELLED
              and s.startsAt >= :from and s.startsAt < :to
            """)
    List<SessionAttendance> findForEnrollmentInRange(Long enrollmentId, Instant from, Instant to);

    /** Attendance marks of the given enrollments across all sessions. */
    List<SessionAttendance> findByEnrollmentIdIn(Collection<Long> enrollmentIds);

    /** Attendance of one enrollment on sessions that were not cancelled, oldest session first. */
    @Query("""
            select a from SessionAttendance a, ClassSession s
            where a.sessionId = s.id and a.enrollmentId = :enrollmentId
              and s.deletedAt is null
              and s.sessionStatus <> org.example.be.entity.classroom.ClassSession.Status.CANCELLED
            order by s.startsAt, a.id
            """)
    List<SessionAttendance> findActiveForEnrollment(Long enrollmentId);
}
