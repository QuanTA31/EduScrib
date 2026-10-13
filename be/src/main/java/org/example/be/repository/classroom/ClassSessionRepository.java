package org.example.be.repository.classroom;

import org.example.be.entity.classroom.ClassSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClassSessionRepository extends JpaRepository<ClassSession, Long> {

    /** Session by id scoped to the owning teacher (tenant check). */
    Optional<ClassSession> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /**
     * Whether a session was already generated for this weekly slot occurrence (identified by the original start, so a
     * moved session still counts); deleted/cancelled sessions count too.
     */
    @Query("""
            select count(s) > 0 from ClassSession s
            where s.weeklyScheduleId = :slotId and coalesce(s.rescheduledFrom, s.startsAt) = :startsAt
            """)
    boolean existsOccurrence(Long slotId, Instant startsAt);

    /** Teacher's sessions overlapping the [from, to) range, ordered by start. */
    @Query("""
            select s from ClassSession s
            where s.teacherId = :teacherId and s.deletedAt is null
              and s.startsAt < :to and s.endsAt > :from
            order by s.startsAt
            """)
    List<ClassSession> findTeacherSessionsInRange(Long teacherId, Instant from, Instant to);

    /** Sessions of the given classes overlapping the [from, to) range, ordered by start. */
    @Query("""
            select s from ClassSession s
            where s.classId in :classIds and s.deletedAt is null
              and s.startsAt < :to and s.endsAt > :from
            order by s.startsAt
            """)
    List<ClassSession> findForClassesInRange(Collection<Long> classIds, Instant from, Instant to);

    /** All non-deleted sessions of a class, ordered by start. */
    @Query("""
            select s from ClassSession s
            where s.classId = :classId and s.deletedAt is null
            order by s.startsAt
            """)
    List<ClassSession> findByClass(Long classId);

    /** Overlap check used for the (non-blocking) schedule conflict warning. */
    @Query("""
            select s from ClassSession s
            where s.teacherId = :teacherId and s.deletedAt is null
              and s.sessionStatus <> org.example.be.entity.classroom.ClassSession.Status.CANCELLED
              and s.startsAt < :endsAt and s.endsAt > :startsAt
              and (:excludeId is null or s.id <> :excludeId)
            """)
    List<ClassSession> findOverlapping(Long teacherId, Instant startsAt, Instant endsAt, Long excludeId);

    /** [classId, first start] of the next scheduled session at or after {@code from}, for many classes at once. */
    @Query("""
            select s.classId, min(s.startsAt) from ClassSession s
            where s.classId in :classIds and s.deletedAt is null
              and s.sessionStatus = org.example.be.entity.classroom.ClassSession.Status.SCHEDULED
              and s.startsAt >= :from
            group by s.classId
            """)
    List<Object[]> findNextScheduledStarts(java.util.Collection<Long> classIds, Instant from);

    /** Scheduled (not cancelled/completed) sessions of a class starting at or after {@code from}. */
    @Query("""
            select s from ClassSession s
            where s.classId = :classId and s.deletedAt is null
              and s.sessionStatus = org.example.be.entity.classroom.ClassSession.Status.SCHEDULED
              and s.startsAt >= :from
            """)
    List<ClassSession> findFutureScheduled(Long classId, Instant from);

    /** Future sessions of a class that were cancelled because the class was paused/ended (restored on re-open). */
    @Query("""
            select s from ClassSession s
            where s.classId = :classId and s.deletedAt is null
              and s.sessionStatus = org.example.be.entity.classroom.ClassSession.Status.CANCELLED
              and s.cancelledByClassStatus = true
              and s.startsAt >= :from
            """)
    List<ClassSession> findFutureCancelledByClassStatus(Long classId, Instant from);
}
