package org.example.be.service.reporting;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.assessment.Test;
import org.example.be.repository.assessment.TestRepository;
import org.example.be.entity.classroom.Classroom;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.entity.reporting.ReportTemplate.DataSource;
import org.example.be.entity.grading.GradeComponent;
import org.example.be.service.grading.GradePeriods;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Data behind report templates. Each source lists its fields here — the same list validates uploaded templates
 * and is shown to teachers as the placeholder guide ({@code {{class.name}}}, {@code {{row.student_name}}}, …).
 */
@Service
@RequiredArgsConstructor
public class ReportDataService {

    public record Field(String key, String label) {
    }

    public record SourceSpec(DataSource source, String label, boolean needsClass, boolean needsTest, boolean needsPeriod,
                             List<Field> singles, List<Field> rowFields) {
    }

    /**
     * Report parameters; componentIds (GRADES only) are the chosen grade components in column order component_1..N,
     * null/empty = grade book order.
     */
    public record ReportParams(Long classId, Long testId, LocalDate from, LocalDate to, List<Long> componentIds) {
    }

    public record ReportData(Map<String, Object> singles, List<Map<String, Object>> rows) {
    }

    private static final int MAX_COMPONENTS = 10;

    private static final List<Field> COMMON = List.of(
            new Field("teacher.name", "Tên giáo viên"), new Field("teacher.phone", "Số điện thoại giáo viên"),
            new Field("today", "Ngày xuất báo cáo"), new Field("period.from", "Từ ngày"), new Field("period.to", "Đến ngày"),
            new Field("row_count", "Số dòng dữ liệu"));
    private static final List<Field> CLASS = List.of(
            new Field("class.name", "Tên lớp"), new Field("class.subject", "Môn"), new Field("class.grade", "Khối/lớp"),
            new Field("class.student_count", "Sĩ số"));

    public static final Map<DataSource, SourceSpec> SPECS = specs();

    private final JdbcClient jdbc;
    private final ClassroomAccess access;
    private final TestRepository testRepository;
    private final EduscribProperties properties;

    /** Field catalog of the five data sources (shown to teachers as the variable guide). */
    private static Map<DataSource, SourceSpec> specs() {
        Map<DataSource, SourceSpec> map = new LinkedHashMap<>();
        map.put(DataSource.CLASS_ROSTER, new SourceSpec(DataSource.CLASS_ROSTER, "Danh sách lớp", true, false, false,
                concat(COMMON, CLASS), List.of(
                new Field("row.stt", "STT"), new Field("row.student_name", "Tên học viên"),
                new Field("row.date_of_birth", "Ngày sinh"), new Field("row.enrolled_on", "Ngày vào lớp"),
                new Field("row.status", "Trạng thái"), new Field("row.account", "Có tài khoản"),
                new Field("row.guardian_email", "Email phụ huynh"), new Field("row.present", "Số buổi có mặt (cả trễ)"),
                new Field("row.absent", "Số buổi vắng"))));
        map.put(DataSource.ATTENDANCE, new SourceSpec(DataSource.ATTENDANCE, "Điểm danh theo kỳ", true, false, true,
                concat(COMMON, CLASS, List.of(new Field("class.session_count", "Số buổi đã học trong kỳ"))), List.of(
                new Field("row.stt", "STT"), new Field("row.student_name", "Tên học viên"),
                new Field("row.sessions", "Số buổi được điểm danh"), new Field("row.present", "Có mặt"),
                new Field("row.late", "Đi trễ"), new Field("row.absent_excused", "Vắng có phép"),
                new Field("row.absent_unexcused", "Vắng không phép"), new Field("row.attendance_rate", "Tỉ lệ chuyên cần (%)"))));
        map.put(DataSource.TUITION, new SourceSpec(DataSource.TUITION, "Học phí theo kỳ", true, false, true,
                concat(COMMON, CLASS, List.of(new Field("total.amount", "Tổng phải thu"), new Field("total.paid", "Tổng đã thu"),
                        new Field("total.remaining", "Tổng còn lại"))), List.of(
                new Field("row.stt", "STT"), new Field("row.student_name", "Tên học viên"),
                new Field("row.invoice_number", "Số phiếu"), new Field("row.period_from", "Kỳ từ ngày"),
                new Field("row.period_to", "Kỳ đến ngày"), new Field("row.subtotal", "Tổng cộng"),
                new Field("row.discount", "Giảm trừ"), new Field("row.total", "Phải đóng"), new Field("row.paid", "Đã đóng"),
                new Field("row.remaining", "Còn lại"), new Field("row.due_date", "Hạn đóng"), new Field("row.status", "Trạng thái"))));
        List<Field> gradeSingles = new ArrayList<>(concat(COMMON, CLASS));
        List<Field> gradeRows = new ArrayList<>(List.of(new Field("row.stt", "STT"), new Field("row.student_name", "Tên học viên")));
        for (int i = 1; i <= MAX_COMPONENTS; i++) {
            gradeSingles.add(new Field("component_" + i + ".name", "Tên đầu điểm thứ " + i));
            gradeSingles.add(new Field("component_" + i + ".weight", "Trọng số đầu điểm thứ " + i + " (%)"));
            gradeSingles.add(new Field("component_" + i + ".period", "Kỳ của đầu điểm thứ " + i));
            gradeRows.add(new Field("row.component_" + i, "Điểm đầu điểm thứ " + i));
        }
        gradeRows.add(new Field("row.final_score", "Điểm tổng"));
        map.put(DataSource.GRADES, new SourceSpec(DataSource.GRADES, "Bảng điểm", true, false, false, gradeSingles, gradeRows));
        map.put(DataSource.TEST_RESULTS, new SourceSpec(DataSource.TEST_RESULTS, "Kết quả bài kiểm tra", false, true, false,
                concat(COMMON, List.of(new Field("test.title", "Tên bài kiểm tra"), new Field("test.max_score", "Điểm tối đa"),
                        new Field("class.name", "Tên lớp"))), List.of(
                new Field("row.stt", "STT"), new Field("row.taker_name", "Tên người làm"),
                new Field("row.student_name", "Học viên (đã ghép)"), new Field("row.submitted_at", "Thời điểm nộp"),
                new Field("row.score", "Điểm"), new Field("row.score10", "Điểm thang 10"), new Field("row.status", "Trạng thái"))));
        return map;
    }

    /** Concatenates field lists. */
    @SafeVarargs
    private static List<Field> concat(List<Field>... lists) {
        List<Field> all = new ArrayList<>();
        for (List<Field> list : lists) {
            all.addAll(list);
        }
        return all;
    }

    /**
     * Loads placeholder values for a data source: teacher/period singles plus class or test data and one map per row;
     * the class/test must belong to the teacher.
     */
    @Transactional(readOnly = true)
    public ReportData load(Long teacherId, DataSource source, ReportParams params) {
        SourceSpec spec = SPECS.get(source);
        ZoneId zone = properties.zoneId();
        LocalDate today = LocalDate.now(zone);
        LocalDate from = params.from() != null ? params.from() : today.withDayOfMonth(1);
        LocalDate to = params.to() != null ? params.to() : today;
        if (to.isBefore(from)) {
            throw ApiException.badRequest("Khoảng thời gian không hợp lệ");
        }
        Map<String, Object> singles = new LinkedHashMap<>();
        Map<String, Object> teacher = jdbc.sql("select full_name, phone_number from identity.teacher_profiles where user_id = ?")
                .param(teacherId).query().singleRow();
        singles.put("teacher.name", teacher.get("full_name"));
        singles.put("teacher.phone", teacher.get("phone_number"));
        singles.put("today", today);
        singles.put("period.from", from);
        singles.put("period.to", to);

        Classroom classroom = null;
        if (spec.needsClass()) {
            if (params.classId() == null) {
                throw ApiException.badRequest("Chọn lớp để xuất báo cáo");
            }
            classroom = access.requireClass(teacherId, params.classId());
            putClass(singles, classroom);
        }
        List<Map<String, Object>> rows = switch (source) {
            case CLASS_ROSTER -> roster(classroom);
            case ATTENDANCE -> attendance(classroom, from, to, zone, singles);
            case TUITION -> tuition(classroom, from, to, singles);
            case GRADES -> grades(classroom, params.componentIds(), singles);
            case TEST_RESULTS -> testResults(teacherId, params, singles);
        };
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).put("row.stt", i + 1);
        }
        singles.put("row_count", rows.size());
        return new ReportData(singles, rows);
    }

    /** Adds class name, grade, subject and current student count. */
    private void putClass(Map<String, Object> singles, Classroom c) {
        singles.put("class.name", c.getClassName());
        singles.put("class.grade", c.getGradeLevel());
        singles.put("class.subject", c.getSubjectId() == null ? null : jdbc.sql("select subject_name from classroom.subjects where id = ?")
                .param(c.getSubjectId()).query(String.class).optional().orElse(null));
        singles.put("class.student_count", jdbc.sql("""
                        select count(*) from classroom.class_enrollments where class_id = ? and deleted_at is null
                          and enrollment_status <> 'WITHDRAWN'
                        """).param(c.getId()).query(Long.class).single());
    }

    /** Roster rows: name, birth date, enrollment date/status, account, guardian email and present/absent counts. */
    private List<Map<String, Object>> roster(Classroom c) {
        return jdbc.sql("""
                        select s.display_name, s.date_of_birth, e.enrolled_on, e.enrollment_status, s.user_id is not null as has_account,
                               s.guardian_email,
                               (select count(*) from classroom.session_attendances a where a.enrollment_id = e.id
                                  and a.attendance_status in ('PRESENT', 'LATE')) as present,
                               (select count(*) from classroom.session_attendances a where a.enrollment_id = e.id
                                  and a.attendance_status in ('ABSENT_EXCUSED', 'ABSENT_UNEXCUSED')) as absent
                        from classroom.class_enrollments e join identity.students s on s.id = e.student_id
                        where e.class_id = ? and e.deleted_at is null
                        order by e.enrollment_status = 'WITHDRAWN', s.display_name
                        """).param(c.getId()).query((rs, i) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("row.student_name", rs.getString("display_name"));
            row.put("row.date_of_birth", toDate(rs.getDate("date_of_birth")));
            row.put("row.enrolled_on", toDate(rs.getDate("enrolled_on")));
            row.put("row.status", switch (rs.getString("enrollment_status")) {
                case "ACTIVE" -> "Đang học";
                case "PAUSED" -> "Tạm nghỉ";
                default -> "Đã nghỉ";
            });
            row.put("row.account", rs.getBoolean("has_account") ? "Có" : "Không");
            row.put("row.guardian_email", rs.getString("guardian_email"));
            row.put("row.present", rs.getLong("present"));
            row.put("row.absent", rs.getLong("absent"));
            return row;
        }).list();
    }

    /** Attendance rows per student for sessions in the period, plus the number of completed sessions. */
    private List<Map<String, Object>> attendance(Classroom c, LocalDate from, LocalDate to, ZoneId zone, Map<String, Object> singles) {
        Timestamp start = Timestamp.from(from.atStartOfDay(zone).toInstant());
        Timestamp end = Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant());
        singles.put("class.session_count", jdbc.sql("""
                        select count(*) from classroom.class_sessions where class_id = ? and deleted_at is null
                          and session_status = 'COMPLETED' and starts_at >= ? and starts_at < ?
                        """).params(c.getId(), start, end).query(Long.class).single());
        return jdbc.sql("""
                        select s.display_name,
                               count(a.id) as sessions,
                               count(a.id) filter (where a.attendance_status = 'PRESENT') as present,
                               count(a.id) filter (where a.attendance_status = 'LATE') as late,
                               count(a.id) filter (where a.attendance_status = 'ABSENT_EXCUSED') as absent_excused,
                               count(a.id) filter (where a.attendance_status = 'ABSENT_UNEXCUSED') as absent_unexcused
                        from classroom.class_enrollments e
                        join identity.students s on s.id = e.student_id
                        left join classroom.session_attendances a on a.enrollment_id = e.id and a.session_id in (
                          select cs.id from classroom.class_sessions cs where cs.class_id = e.class_id and cs.deleted_at is null
                            and cs.session_status <> 'CANCELLED' and cs.starts_at >= ? and cs.starts_at < ?)
                        where e.class_id = ? and e.deleted_at is null
                        group by e.id, s.display_name
                        having count(a.id) > 0 or bool_or(e.enrollment_status <> 'WITHDRAWN')
                        order by s.display_name
                        """).params(start, end, c.getId()).query((rs, i) -> {
            long sessions = rs.getLong("sessions");
            long attended = rs.getLong("present") + rs.getLong("late");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("row.student_name", rs.getString("display_name"));
            row.put("row.sessions", sessions);
            row.put("row.present", rs.getLong("present"));
            row.put("row.late", rs.getLong("late"));
            row.put("row.absent_excused", rs.getLong("absent_excused"));
            row.put("row.absent_unexcused", rs.getLong("absent_unexcused"));
            row.put("row.attendance_rate", sessions == 0 ? null
                    : BigDecimal.valueOf(attended * 100.0 / sessions).setScale(1, RoundingMode.HALF_UP));
            return row;
        }).list();
    }

    /** Issued invoices overlapping the period with paid/remaining and status, plus class totals. */
    private List<Map<String, Object>> tuition(Classroom c, LocalDate from, LocalDate to, Map<String, Object> singles) {
        List<Map<String, Object>> rows = jdbc.sql("""
                        select s.display_name, b.invoice_number, b.billing_period_start, b.billing_period_end, i.subtotal_amount,
                               i.discount_amount, b.total_amount, b.paid_amount, b.remaining_amount, b.due_date,
                               b.invoice_status, b.is_overdue
                        from finance.tuition_invoice_balances_view b
                        join finance.tuition_invoices i on i.id = b.invoice_id
                        join identity.students s on s.id = b.student_id
                        where b.class_id = ? and b.invoice_status not in ('DRAFT', 'VOID')
                          and b.billing_period_start <= ? and b.billing_period_end >= ?
                        order by s.display_name, b.billing_period_start
                        """).params(c.getId(), Date.valueOf(to), Date.valueOf(from)).query((rs, i) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("row.student_name", rs.getString("display_name"));
            row.put("row.invoice_number", rs.getString("invoice_number"));
            row.put("row.period_from", toDate(rs.getDate("billing_period_start")));
            row.put("row.period_to", toDate(rs.getDate("billing_period_end")));
            row.put("row.subtotal", rs.getLong("subtotal_amount"));
            row.put("row.discount", rs.getLong("discount_amount"));
            row.put("row.total", rs.getLong("total_amount"));
            row.put("row.paid", rs.getLong("paid_amount"));
            row.put("row.remaining", rs.getLong("remaining_amount"));
            row.put("row.due_date", toDate(rs.getDate("due_date")));
            row.put("row.status", rs.getBoolean("is_overdue") ? "Quá hạn" : switch (rs.getString("invoice_status")) {
                case "PAID" -> "Đã đóng";
                case "PARTIALLY_PAID" -> "Đóng một phần";
                default -> "Chưa đóng";
            });
            return row;
        }).list();
        singles.put("total.amount", rows.stream().mapToLong(r -> (Long) r.get("row.total")).sum());
        singles.put("total.paid", rows.stream().mapToLong(r -> (Long) r.get("row.paid")).sum());
        singles.put("total.remaining", rows.stream().mapToLong(r -> (Long) r.get("row.remaining")).sum());
        return rows;
    }

    /**
     * Teacher-side grade book (all scores, published or not): the teacher is the one exporting it. Slot
     * {@code component_N} is the N-th id of {@code componentIds} (null/empty = the first 10 components in grade book
     * order); a missing score leaves the cell empty and {@code row.final_score} is never recomputed for the chosen set.
     *
     * @throws ApiException 400 for more than 10, duplicate or null ids; 404 when an id is not a live component of the class
     */
    private List<Map<String, Object>> grades(Classroom c, List<Long> componentIds, Map<String, Object> singles) {
        List<Map<String, Object>> components = jdbc.sql("""
                        select id, component_name, weight_percent, period_type, period_start, period_end
                        from learning.grade_components
                        where class_id = ? and deleted_at is null order by display_order, id
                        """).param(c.getId()).query().listOfRows();
        List<Map<String, Object>> slots = selectComponents(components, componentIds);
        Map<Long, Integer> indexOf = new LinkedHashMap<>();
        for (int i = 0; i < slots.size(); i++) {
            Map<String, Object> comp = slots.get(i);
            indexOf.put(((Number) comp.get("id")).longValue(), i + 1);
            singles.put("component_" + (i + 1) + ".name", comp.get("component_name"));
            singles.put("component_" + (i + 1) + ".weight", comp.get("weight_percent"));
            singles.put("component_" + (i + 1) + ".period", GradePeriods.label(
                    GradeComponent.PeriodType.valueOf((String) comp.get("period_type")),
                    asLocalDate(comp.get("period_start")), asLocalDate(comp.get("period_end"))));
        }
        Map<Long, Map<String, Object>> rows = new LinkedHashMap<>();
        jdbc.sql("""
                        select e.id as enrollment_id, s.display_name, fg.final_score
                        from classroom.class_enrollments e join identity.students s on s.id = e.student_id
                        left join learning.enrollment_final_grades_view fg on fg.enrollment_id = e.id
                        where e.class_id = ? and e.deleted_at is null and e.enrollment_status <> 'WITHDRAWN'
                        order by s.display_name
                        """).param(c.getId()).query(rs -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("row.student_name", rs.getString("display_name"));
            row.put("row.final_score", rs.getBigDecimal("final_score"));
            rows.put(rs.getLong("enrollment_id"), row);
        });
        jdbc.sql("""
                        select component_id, enrollment_id, component_average from learning.enrollment_grade_component_scores_view
                        where class_id = ?
                        """).param(c.getId()).query(rs -> {
            Map<String, Object> row = rows.get(rs.getLong("enrollment_id"));
            Integer index = indexOf.get(rs.getLong("component_id"));
            if (row != null && index != null) {
                BigDecimal avg = rs.getBigDecimal("component_average");
                row.put("row.component_" + index, avg == null ? null : avg.setScale(2, RoundingMode.HALF_UP));
            }
        });
        return new ArrayList<>(rows.values());
    }

    /** Submitted attempts of one of the teacher's tests with scores out of the maximum and out of 10. */
    private List<Map<String, Object>> testResults(Long teacherId, ReportParams params, Map<String, Object> singles) {
        if (params.testId() == null) {
            throw ApiException.badRequest("Chọn bài kiểm tra để xuất báo cáo");
        }
        Test test = testRepository.findByIdAndTeacherIdAndDeletedAtIsNull(params.testId(), teacherId)
                .orElseThrow(() -> ApiException.notFound("bài kiểm tra"));
        BigDecimal max = jdbc.sql("select coalesce(sum(points), 0) from learning.test_questions where test_id = ?")
                .param(test.getId()).query(BigDecimal.class).single();
        singles.put("test.title", test.getTestTitle());
        singles.put("test.max_score", max);
        singles.put("class.name", test.getClassId() == null ? null
                : jdbc.sql("select class_name from classroom.classes where id = ?").param(test.getClassId()).query(String.class).single());
        return jdbc.sql("""
                        select a.taker_name, st.display_name, a.submitted_at, a.total_score, a.attempt_status
                        from learning.test_attempts a
                        left join identity.students st on st.id = coalesce(a.student_id, a.matched_student_id)
                        where a.test_id = ? and a.attempt_status <> 'IN_PROGRESS'
                        order by coalesce(st.display_name, a.taker_name), a.submitted_at
                        """).param(test.getId()).query((rs, i) -> {
            BigDecimal score = rs.getBigDecimal("total_score");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("row.taker_name", rs.getString("taker_name"));
            row.put("row.student_name", rs.getString("display_name"));
            Timestamp submitted = rs.getTimestamp("submitted_at");
            row.put("row.submitted_at", submitted == null ? null : submitted.toInstant().atZone(properties.zoneId()).toLocalDateTime());
            row.put("row.score", score);
            row.put("row.score10", score == null || max.signum() == 0 ? null
                    : score.multiply(BigDecimal.TEN).divide(max, 2, RoundingMode.HALF_UP));
            row.put("row.status", "GRADED".equals(rs.getString("attempt_status")) ? "Đã chấm" : "Đã nộp");
            return row;
        }).list();
    }

    /**
     * Picks the report slots: the first 10 components in grade book order when nothing is chosen, otherwise exactly
     * the chosen components in the chosen order. Only components of the already-authorized class are looked up, so an
     * id of another class or teacher is reported as not found (tenant-safe 404).
     */
    private static List<Map<String, Object>> selectComponents(List<Map<String, Object>> components, List<Long> componentIds) {
        if (componentIds == null || componentIds.isEmpty()) {
            return components.subList(0, Math.min(components.size(), MAX_COMPONENTS));
        }
        if (componentIds.size() > MAX_COMPONENTS) {
            throw ApiException.badRequest("Chọn tối đa 10 đầu điểm");
        }
        // stream check: List.of(...).contains(null) throws instead of returning false
        if (componentIds.stream().anyMatch(Objects::isNull) || new HashSet<>(componentIds).size() != componentIds.size()) {
            throw ApiException.badRequest("Mỗi đầu điểm chỉ chọn một lần");
        }
        Map<Long, Map<String, Object>> byId = new HashMap<>();
        for (Map<String, Object> comp : components) {
            byId.put(((Number) comp.get("id")).longValue(), comp);
        }
        List<Map<String, Object>> slots = new ArrayList<>();
        for (Long id : componentIds) {
            Map<String, Object> comp = byId.get(id);
            if (comp == null) {
                throw ApiException.notFound("đầu điểm");
            }
            slots.add(comp);
        }
        return slots;
    }

    /** SQL date to LocalDate; null-safe. */
    private static LocalDate toDate(Date date) {
        return date == null ? null : date.toLocalDate();
    }

    /** A date column read through {@code listOfRows()} (java.sql.Date or LocalDate depending on the driver) to LocalDate. */
    private static LocalDate asLocalDate(Object value) {
        if (value instanceof Date date) {
            return toDate(date);
        }
        return value instanceof LocalDate localDate ? localDate : null;
    }
}
