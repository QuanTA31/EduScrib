package org.example.be.service.reporting;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.assessment.AssessmentDtos.TopicMastery;
import org.example.be.service.assessment.TopicMasteryService;
import org.example.be.auth.entity.User;
import org.example.be.auth.repository.UserRepository;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.service.notification.EmailService;
import org.example.be.service.notification.NotificationService;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportResponse;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportSummary;
import org.example.be.entity.reporting.MonthlyStudentReport;
import org.example.be.repository.reporting.MonthlyStudentReportRepository;
import org.example.be.entity.user.Student;
import org.example.be.repository.user.StudentRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Module 5 monthly report per student and class. The snapshot is rebuilt while the report is a draft and frozen
 * once published (then the student and parent see it; account holders get an in-app notice and an email).
 */
@Service
@RequiredArgsConstructor
public class MonthlyReportService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MM/yyyy");

    private final MonthlyStudentReportRepository reportRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final StudentRepository studentRepository;
    private final UserRepository userRepository;
    private final ClassroomAccess access;
    private final TopicMasteryService masteryService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final JdbcClient jdbc;
    private final JsonMapper jsonMapper;
    private final EduscribProperties properties;

    /** Reports of a class for the month containing {@code month}, sorted by student name. */
    @Transactional(readOnly = true)
    public List<MonthlyReportSummary> list(Long teacherId, Long classId, LocalDate month) {
        access.requireClass(teacherId, classId);
        LocalDate first = month.withDayOfMonth(1);
        return reportRepository.findByClassIdAndReportMonthOrderById(classId, first).stream().map(this::summary)
                .sorted(java.util.Comparator.comparing(MonthlyReportSummary::studentName)).toList();
    }

    /**
     * Full reports of a class for the month containing {@code month}, sorted by student name (for the class-wide PDF
     * zip); 404 if the class is not the teacher's, 400 when no report exists yet.
     */
    @Transactional(readOnly = true)
    public List<MonthlyReportResponse> classReports(Long teacherId, Long classId, LocalDate month) {
        access.requireClass(teacherId, classId);
        List<MonthlyReportResponse> reports = reportRepository
                .findByClassIdAndReportMonthOrderById(classId, month.withDayOfMonth(1)).stream().map(this::toResponse)
                .sorted(java.util.Comparator.comparing(MonthlyReportResponse::studentName)).toList();
        if (reports.isEmpty()) {
            throw ApiException.badRequest("Chưa có báo cáo tháng này — bấm “Tạo / cập nhật báo cáo” trước");
        }
        return reports;
    }

    /** Creates (or refreshes unpublished) reports for every student who attended the class during the month. */
    @Transactional
    public List<MonthlyReportSummary> generate(Long teacherId, Long classId, LocalDate month) {
        Classroom classroom = access.requireClass(teacherId, classId);
        LocalDate first = month.withDayOfMonth(1);
        LocalDate last = first.plusMonths(1).minusDays(1);
        if (first.isAfter(LocalDate.now(properties.zoneId()))) {
            throw ApiException.badRequest("Chưa đến tháng này");
        }
        for (ClassEnrollment e : enrollmentRepository.findByClassIdAndDeletedAtIsNull(classId)) {
            boolean activeInMonth = !e.getEnrolledOn().isAfter(last) && (e.getLeftOn() == null || !e.getLeftOn().isBefore(first));
            if (!activeInMonth) {
                continue;
            }
            MonthlyStudentReport report = reportRepository.findByEnrollmentIdAndReportMonth(e.getId(), first).orElse(null);
            if (report != null && report.getPublishedAt() != null) {
                continue; // frozen
            }
            if (report == null) {
                report = new MonthlyStudentReport();
                report.setTeacherId(teacherId);
                report.setClassId(classId);
                report.setEnrollmentId(e.getId());
                report.setReportMonth(first);
            }
            report.setReportSnapshot(jsonMapper.writeValueAsString(snapshot(classroom, e, first, last)));
            reportRepository.save(report);
        }
        return list(teacherId, classId, first);
    }

    /** One report of the teacher. */
    @Transactional(readOnly = true)
    public MonthlyReportResponse get(Long teacherId, Long reportId) {
        return toResponse(requireReport(teacherId, reportId));
    }

    /** Saves or clears the teacher's comment on a report. */
    @Transactional
    public MonthlyReportResponse updateComment(Long teacherId, Long reportId, String comment) {
        MonthlyStudentReport report = requireReport(teacherId, reportId);
        report.setTeacherComment(comment == null || comment.isBlank() ? null : comment.trim());
        return toResponse(report);
    }

    /** Refresh one draft with the latest data. */
    @Transactional
    public MonthlyReportResponse regenerate(Long teacherId, Long reportId) {
        MonthlyStudentReport report = requireReport(teacherId, reportId);
        if (report.getPublishedAt() != null) {
            throw ApiException.badRequest("Báo cáo đã gửi, hãy thu hồi trước khi cập nhật số liệu");
        }
        Classroom classroom = access.requireClass(teacherId, report.getClassId());
        ClassEnrollment e = enrollmentRepository.findById(report.getEnrollmentId()).orElseThrow();
        report.setReportSnapshot(jsonMapper.writeValueAsString(snapshot(classroom, e, report.getReportMonth(),
                report.getReportMonth().plusMonths(1).minusDays(1))));
        return toResponse(report);
    }

    /** Publishes the given unpublished reports and notifies each student; returns how many were published. */
    @Transactional
    public int publish(Long teacherId, List<Long> reportIds) {
        int published = 0;
        for (Long id : reportIds) {
            MonthlyStudentReport report = requireReport(teacherId, id);
            if (report.getPublishedAt() != null) {
                continue;
            }
            report.setPublishedAt(Instant.now());
            published++;
            notifyStudent(report);
        }
        return published;
    }

    /** Withdraws a published report from the student. */
    @Transactional
    public MonthlyReportResponse unpublish(Long teacherId, Long reportId) {
        MonthlyStudentReport report = requireReport(teacherId, reportId);
        report.setPublishedAt(null);
        return toResponse(report);
    }

    // ----- student side -----

    /** Published reports of the student across all classes, newest month first. */
    @Transactional(readOnly = true)
    public List<MonthlyReportResponse> forStudent(Long userId) {
        Student student = studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
        List<Long> enrollmentIds = enrollmentRepository.findByStudentIdAndDeletedAtIsNull(student.getId()).stream()
                .map(ClassEnrollment::getId).toList();
        if (enrollmentIds.isEmpty()) {
            return List.of();
        }
        return reportRepository.findByEnrollmentIdInAndPublishedAtIsNotNullOrderByReportMonthDesc(enrollmentIds).stream()
                .map(this::toResponse).toList();
    }

    /** One report visible to the student; 404 otherwise. */
    @Transactional(readOnly = true)
    public MonthlyReportResponse forStudent(Long userId, Long reportId) {
        return forStudent(userId).stream().filter(r -> r.id().equals(reportId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("báo cáo"));
    }

    // ----- snapshot -----

    /**
     * Builds the JSON snapshot for one enrollment and month: attendance, published grades, test results, topic mastery
     * and tuition.
     */
    private Map<String, Object> snapshot(Classroom classroom, ClassEnrollment enrollment, LocalDate first, LocalDate last) {
        ZoneId zone = ZoneId.of(classroom.getTimezone());
        Timestamp from = Timestamp.from(first.atStartOfDay(zone).toInstant());
        Timestamp to = Timestamp.from(last.plusDays(1).atStartOfDay(zone).toInstant());
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("month", first.toString());

        List<Map<String, Object>> sessions = jdbc.sql("""
                        select cs.starts_at, cs.lesson_topic, a.attendance_status, a.note
                        from classroom.class_sessions cs
                        left join classroom.session_attendances a on a.session_id = cs.id and a.enrollment_id = ?
                        where cs.class_id = ? and cs.deleted_at is null and cs.session_status <> 'CANCELLED'
                          and cs.starts_at >= ? and cs.starts_at < ? and cs.starts_at < now()
                        order by cs.starts_at
                        """).params(enrollment.getId(), classroom.getId(), from, to).query((rs, i) -> {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("date", rs.getTimestamp("starts_at").toInstant().atZone(zone).toLocalDate().toString());
            s.put("topic", rs.getString("lesson_topic"));
            s.put("status", rs.getString("attendance_status"));
            s.put("note", rs.getString("note"));
            return s;
        }).list();
        long marked = sessions.stream().filter(s -> s.get("status") != null).count();
        long present = sessions.stream().filter(s -> "PRESENT".equals(s.get("status"))).count();
        long late = sessions.stream().filter(s -> "LATE".equals(s.get("status"))).count();
        Map<String, Object> attendance = new LinkedHashMap<>();
        attendance.put("sessions", marked);
        attendance.put("present", present);
        attendance.put("late", late);
        attendance.put("absentExcused", sessions.stream().filter(s -> "ABSENT_EXCUSED".equals(s.get("status"))).count());
        attendance.put("absentUnexcused", sessions.stream().filter(s -> "ABSENT_UNEXCUSED".equals(s.get("status"))).count());
        attendance.put("rate", marked == 0 ? null : Math.round((present + late) * 100.0 / marked));
        snap.put("attendance", attendance);
        snap.put("sessions", sessions);

        // Only what the student may already see: published components and the published final score.
        List<Map<String, Object>> components = jdbc.sql("""
                        select component_name, weight_percent, component_average, published_final_score
                        from learning.student_visible_grades_view
                        where enrollment_id = ? order by display_order
                        """).param(enrollment.getId()).query((rs, i) -> {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("name", rs.getString("component_name"));
            c.put("weight", rs.getBigDecimal("weight_percent"));
            c.put("average", rs.getBigDecimal("component_average"));
            c.put("finalScore", rs.getBigDecimal("published_final_score"));
            return c;
        }).list();
        Map<String, Object> grades = new LinkedHashMap<>();
        grades.put("components", components.stream().map(c -> {
            Map<String, Object> copy = new LinkedHashMap<>(c);
            copy.remove("finalScore");
            return copy;
        }).toList());
        grades.put("finalScore", components.isEmpty() ? null : components.getFirst().get("finalScore"));
        snap.put("grades", grades);

        snap.put("tests", jdbc.sql("""
                        select te.test_title, a.submitted_at, a.total_score,
                               (select sum(tq.points) from learning.test_questions tq where tq.test_id = te.id) as max_score
                        from learning.test_attempts a join learning.tests te on te.id = a.test_id
                        where te.teacher_id = ?
                          and (a.student_id = ? or (a.student_id is null and a.matched_student_id = ?))
                          and a.attempt_status = 'GRADED' and te.result_visibility <> 'HIDDEN'
                          and a.submitted_at >= ? and a.submitted_at < ?
                        order by a.submitted_at
                        """).params(classroom.getTeacherId(), enrollment.getStudentId(), enrollment.getStudentId(), from, to)
                .query((rs, i) -> {
            Map<String, Object> t = new LinkedHashMap<>();
            BigDecimal score = rs.getBigDecimal("total_score");
            BigDecimal max = rs.getBigDecimal("max_score");
            t.put("title", rs.getString("test_title"));
            t.put("date", rs.getTimestamp("submitted_at").toInstant().atZone(zone).toLocalDate().toString());
            t.put("score10", score == null || max == null || max.signum() == 0 ? null
                    : score.multiply(BigDecimal.TEN).divide(max, 2, java.math.RoundingMode.HALF_UP));
            return t;
        }).list());

        List<TopicMastery> topics = masteryService.forStudent(classroom.getTeacherId(), enrollment.getStudentId(), to.toInstant());
        snap.put("topics", topics.stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t.topicName());
            m.put("percent", t.percent());
            m.put("level", t.level());
            return m;
        }).toList());

        snap.put("tuition", jdbc.sql("""
                        select b.invoice_number, b.billing_period_start, b.billing_period_end, b.total_amount, b.paid_amount,
                               b.remaining_amount, b.is_overdue, b.invoice_status
                        from finance.tuition_invoice_balances_view b
                        where b.enrollment_id = ? and b.invoice_status not in ('DRAFT', 'VOID')
                          and b.billing_period_start <= ? and b.billing_period_end >= ?
                        order by b.billing_period_start
                        """).params(enrollment.getId(), Date.valueOf(last), Date.valueOf(first)).query((rs, i) -> {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("invoiceNumber", rs.getString("invoice_number"));
            t.put("periodFrom", rs.getDate("billing_period_start").toString());
            t.put("periodTo", rs.getDate("billing_period_end").toString());
            t.put("total", rs.getLong("total_amount"));
            t.put("paid", rs.getLong("paid_amount"));
            t.put("remaining", rs.getLong("remaining_amount"));
            t.put("status", rs.getBoolean("is_overdue") ? "OVERDUE" : rs.getString("invoice_status"));
            return t;
        }).list());
        return snap;
    }

    // ----- helpers -----

    /** Notifies the student in-app and emails the student and guardian (account-less students are skipped). */
    private void notifyStudent(MonthlyStudentReport report) {
        ClassEnrollment e = enrollmentRepository.findById(report.getEnrollmentId()).orElseThrow();
        Student student = studentRepository.findById(e.getStudentId()).orElseThrow();
        if (student.getUserId() == null) {
            return; // account-less: the teacher downloads the PDF and sends it
        }
        String className = classroomRepository.findById(report.getClassId()).map(Classroom::getClassName).orElse("");
        String title = "Báo cáo tháng " + MONTH.format(report.getReportMonth()) + " – " + className;
        notificationService.notify(student.getUserId(), "MONTHLY_REPORT_PUBLISHED", title, null, "/learn/reports");
        Set<String> recipients = new LinkedHashSet<>();
        userRepository.findById(student.getUserId()).map(User::getEmail).filter(Objects::nonNull).ifPresent(recipients::add);
        if (student.getGuardianEmail() != null && !student.getGuardianEmail().isBlank()) {
            recipients.add(student.getGuardianEmail().trim().toLowerCase());
        }
        for (String email : recipients) {
            emailService.queue(email, student.getUserId(), "MONTHLY_REPORT", "EduScrib: " + title, title,
                    "Xem báo cáo", "/learn/reports", "Học viên: " + student.getDisplayName(),
                    "Báo cáo gồm chuyên cần, điểm đã công bố, kết quả bài kiểm tra và nhận xét của giáo viên.");
        }
    }

    /** Loads a report owned by the teacher; 404 otherwise. */
    MonthlyStudentReport requireReport(Long teacherId, Long reportId) {
        return reportRepository.findByIdAndTeacherId(reportId, teacherId).orElseThrow(() -> ApiException.notFound("báo cáo"));
    }

    /** Summary row with attendance rate and final score read from the snapshot. */
    private MonthlyReportSummary summary(MonthlyStudentReport r) {
        ClassEnrollment e = enrollmentRepository.findById(r.getEnrollmentId()).orElseThrow();
        Student s = studentRepository.findById(e.getStudentId()).orElseThrow();
        Map<String, Object> snap = jsonMapper.readValue(r.getReportSnapshot(), new TypeReference<LinkedHashMap<String, Object>>() {
        });
        @SuppressWarnings("unchecked")
        Map<String, Object> attendance = (Map<String, Object>) snap.getOrDefault("attendance", Map.of());
        @SuppressWarnings("unchecked")
        Map<String, Object> grades = (Map<String, Object>) snap.getOrDefault("grades", Map.of());
        Object rate = attendance.get("rate");
        Object finalScore = grades.get("finalScore");
        return new MonthlyReportSummary(r.getId(), r.getEnrollmentId(), s.getDisplayName(), s.hasAccount(), r.getReportMonth(),
                r.getPublishedAt() != null, r.getPublishedAt(), r.getTeacherComment(),
                rate == null ? null : ((Number) rate).intValue(),
                finalScore == null ? null : new BigDecimal(finalScore.toString()));
    }

    /** Full report DTO with class, student and teacher names. */
    MonthlyReportResponse toResponse(MonthlyStudentReport r) {
        ClassEnrollment e = enrollmentRepository.findById(r.getEnrollmentId()).orElseThrow();
        Student s = studentRepository.findById(e.getStudentId()).orElseThrow();
        String className = classroomRepository.findById(r.getClassId()).map(Classroom::getClassName).orElse(null);
        Map<String, Object> teacher = jdbc.sql("""
                        select full_name, slogan, phone_number from identity.teacher_profiles where user_id = ?
                        """).param(r.getTeacherId()).query().listOfRows().stream().findFirst().orElse(Map.of());
        return new MonthlyReportResponse(r.getId(), r.getClassId(), className, s.getDisplayName(),
                (String) teacher.get("full_name"), r.getReportMonth(), r.getTeacherComment(), r.getPublishedAt(),
                r.getReportSnapshot(), (String) teacher.get("slogan"), (String) teacher.get("phone_number"));
    }
}
