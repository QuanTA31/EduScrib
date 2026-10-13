package org.example.be.service.classroom;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceAlertResponse;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceSummaryResponse;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/** Attendance numbers for the teacher's schedule screen: totals over a period and students missing too many sessions. */
@Service
@RequiredArgsConstructor
public class AttendanceStatsService {

    private final ClassroomAccess access;
    private final JdbcClient jdbc;
    private final EduscribProperties properties;

    /**
     * Attendance totals of the teacher's sessions between {@code from} and {@code to} (inclusive), optionally for one
     * class: non-cancelled sessions, marks per status and the rate of PRESENT + LATE over all marks (percent, 1 decimal).
     */
    @Transactional(readOnly = true)
    public AttendanceSummaryResponse summary(Long teacherId, LocalDate from, LocalDate to, Long classId) {
        if (to.isBefore(from)) {
            throw ApiException.badRequest("Khoảng thời gian không hợp lệ");
        }
        if (classId != null) {
            access.requireClass(teacherId, classId);
        }
        ZoneId zone = properties.zoneId();
        Timestamp start = Timestamp.from(from.atStartOfDay(zone).toInstant());
        Timestamp end = Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant());
        long sessions = jdbc.sql("""
                        select count(*) from classroom.class_sessions
                        where teacher_id = ? and deleted_at is null and session_status <> 'CANCELLED'
                          and starts_at >= ? and starts_at < ? and (cast(? as bigint) is null or class_id = ?)
                        """).params(teacherId, start, end, classId, classId).query(Long.class).single();
        return jdbc.sql("""
                        select count(*) as marked,
                               count(*) filter (where a.attendance_status = 'PRESENT') as present,
                               count(*) filter (where a.attendance_status = 'LATE') as late,
                               count(*) filter (where a.attendance_status = 'ABSENT_EXCUSED') as absent_excused,
                               count(*) filter (where a.attendance_status = 'ABSENT_UNEXCUSED') as absent_unexcused
                        from classroom.session_attendances a
                        join classroom.class_sessions cs on cs.id = a.session_id
                        where a.teacher_id = ? and cs.deleted_at is null and cs.session_status <> 'CANCELLED'
                          and cs.starts_at >= ? and cs.starts_at < ? and (cast(? as bigint) is null or a.class_id = ?)
                        """).params(teacherId, start, end, classId, classId)
                .query((rs, i) -> {
                    long marked = rs.getLong("marked");
                    long present = rs.getLong("present");
                    long late = rs.getLong("late");
                    double rate = marked == 0 ? 0 : Math.round((present + late) * 1000.0 / marked) / 10.0;
                    return new AttendanceSummaryResponse(from, to, sessions, marked, present, late,
                            rs.getLong("absent_excused"), rs.getLong("absent_unexcused"), rate);
                }).single();
    }

    /**
     * Students of the teacher's classes with more than {@code threshold} absences (excused or not) in the month that
     * contains {@code month}, most absences first, with the teacher's guardian contact for a quick call.
     */
    @Transactional(readOnly = true)
    public List<AttendanceAlertResponse> alerts(Long teacherId, LocalDate month, int threshold) {
        ZoneId zone = properties.zoneId();
        LocalDate first = month.withDayOfMonth(1);
        Timestamp start = Timestamp.from(first.atStartOfDay(zone).toInstant());
        Timestamp end = Timestamp.from(first.plusMonths(1).atStartOfDay(zone).toInstant());
        return jdbc.sql("""
                        select e.id as enrollment_id, e.student_id, s.display_name, ts.student_code, ts.guardian_name,
                               ts.guardian_phone, c.id as class_id, c.class_name,
                               count(*) filter (where a.attendance_status in ('ABSENT_EXCUSED', 'ABSENT_UNEXCUSED')) as absences,
                               count(*) filter (where a.attendance_status = 'ABSENT_EXCUSED') as excused,
                               count(*) filter (where a.attendance_status = 'LATE') as late
                        from classroom.session_attendances a
                        join classroom.class_sessions cs on cs.id = a.session_id
                        join classroom.class_enrollments e on e.id = a.enrollment_id
                        join classroom.classes c on c.id = a.class_id
                        join identity.students s on s.id = e.student_id
                        left join identity.teacher_students ts on ts.teacher_id = a.teacher_id and ts.student_id = e.student_id
                        where a.teacher_id = ? and cs.deleted_at is null and cs.session_status <> 'CANCELLED'
                          and cs.starts_at >= ? and cs.starts_at < ? and e.deleted_at is null
                          and e.enrollment_status <> 'WITHDRAWN' and c.deleted_at is null
                        group by e.id, e.student_id, s.display_name, ts.student_code, ts.guardian_name, ts.guardian_phone,
                                 c.id, c.class_name
                        having count(*) filter (where a.attendance_status in ('ABSENT_EXCUSED', 'ABSENT_UNEXCUSED')) > ?
                        order by absences desc, s.display_name
                        """).params(teacherId, start, end, Math.max(0, threshold))
                .query((rs, i) -> new AttendanceAlertResponse(rs.getLong("enrollment_id"), rs.getLong("student_id"),
                        rs.getString("display_name"), rs.getString("student_code"), rs.getLong("class_id"),
                        rs.getString("class_name"), rs.getLong("absences"), rs.getLong("excused"), rs.getLong("late"),
                        rs.getString("guardian_name"), rs.getString("guardian_phone")))
                .list();
    }
}
