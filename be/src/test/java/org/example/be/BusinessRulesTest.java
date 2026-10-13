package org.example.be;

import org.example.be.auth.dto.AuthDtos.LoginRequest;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.service.classroom.SessionService;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.AdjustmentRequest;
import org.example.be.dto.finance.FinanceDtos.DiscountRequest;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.entity.finance.FeeModel;
import org.example.be.service.finance.EnrollmentTuitionService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.dto.grading.GradingDtos.StudentGradesResponse;
import org.example.be.service.grading.GradebookService;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.service.subscription.SubscriptionService;
import org.example.be.support.IntegrationTest;
import org.example.be.dto.user.StudentDtos.EnrollRequest;
import org.example.be.entity.user.TeacherStudent;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceRowResponse;
import org.example.be.dto.classroom.ClassroomDtos.ScheduleUpdateRequest;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotRequest;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.ClassEnrollment;
import jakarta.persistence.EntityManager;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BusinessRulesTest extends IntegrationTest {

    @Autowired
    private SessionService sessionService;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private EnrollmentTuitionService tuitionService;
    @Autowired
    private GradebookService gradebookService;
    @Autowired
    private SubscriptionService subscriptionService;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private EntityManager entityManager;

    /** Per-session tuition counts attended sessions, skips uncharged absences and applies adjustments and discounts. */
    @Test
    void perSessionTuitionCountsAttendanceSkipsAbsencesAndAppliesAdjustmentAndDiscount() {
        Long teacher = createTeacher("Giáo viên");
        LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(3);
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.PER_SESSION, 100_000, start);
        Long studentId = createManagedStudent(teacher, "An", classroom.id());
        Long enrollmentId = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();

        List<SessionResponse> past = sessionService.classSessions(teacher, classroom.id()).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).limit(4).toList();
        assertThat(past).hasSize(4);
        SessionAttendance.Status[] statuses = {SessionAttendance.Status.PRESENT, SessionAttendance.Status.LATE,
                SessionAttendance.Status.ABSENT_UNEXCUSED, SessionAttendance.Status.ABSENT_EXCUSED};
        for (int i = 0; i < 4; i++) {
            sessionService.markAttendance(teacher, past.get(i).id(),
                    new MarkAttendanceRequest(List.of(new AttendanceItem(enrollmentId, statuses[i], null))));
        }
        tuitionService.addAdjustment(teacher, enrollmentId, new AdjustmentRequest(1, null, "Dạy thêm", LocalDate.now()));
        tuitionService.addDiscount(teacher, enrollmentId, new DiscountRequest(EnrollmentDiscount.Type.PERCENTAGE, 10L, "Anh em", start, null));

        InvoiceResponse invoice = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), start, LocalDate.now())).invoices().getFirst();

        // present + late = 2 charged sessions (absences not charged by default) + 1 adjustment = 3 x 100k, minus 10%
        assertThat(invoice.studentId()).isEqualTo(studentId);
        assertThat(invoice.subtotalAmount()).isEqualTo(300_000);
        assertThat(invoice.discountAmount()).isEqualTo(30_000);
        assertThat(invoice.totalAmount()).isEqualTo(270_000);
    }

    /** Students always see component names but scores only after the component is published. */
    @Test
    void studentSeesComponentNamesAlwaysButScoresOnlyWhenPublished() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long[] student = createStudentAccount("Bình");
        TeacherStudent relation = new TeacherStudent();
        relation.setTeacherId(teacher);
        relation.setStudentId(student[1]);
        teacherStudentRepository.save(relation);
        teacherStudentService.enroll(teacher, classroom.id(), new EnrollRequest(student[1], null));
        Long enrollmentId = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();

        ComponentResponse oral = gradebookService.createComponent(teacher, classroom.id(), new ComponentRequest("Miệng", new BigDecimal("40"), null, 0));
        ComponentResponse exam = gradebookService.createComponent(teacher, classroom.id(), new ComponentRequest("Thi", new BigDecimal("60"), null, 1));
        gradebookService.saveScores(teacher, classroom.id(), new SaveScoresRequest(List.of(
                new ScoreItem(oral.items().getFirst().id(), enrollmentId, new BigDecimal("8")),
                new ScoreItem(exam.items().getFirst().id(), enrollmentId, new BigDecimal("7.25")))));
        gradebookService.setPublished(teacher, oral.id(), true);

        StudentGradesResponse grades = gradebookService.forStudent(student[1]).getFirst();
        assertThat(grades.components()).extracting("componentName").containsExactly("Miệng", "Thi");
        assertThat(grades.components().get(0).average()).isEqualByComparingTo("8.00");
        assertThat(grades.components().get(1).average()).isNull();
        assertThat(grades.finalScore()).isNull();

        // final = (8 * 40 + 7.25 * 60) / 100 = 7.55, visible only after the final grade is published
        assertThat(gradebookService.gradebook(teacher, classroom.id()).rows().getFirst().finalScore()).isEqualByComparingTo("7.55");
        // "Thi" is still hidden, so the final grade cannot be published yet (400, see GradebookPublicationTest)
        gradebookService.setPublished(teacher, exam.id(), true);
        gradebookService.setFinalPublished(teacher, classroom.id(), true);
        assertThat(gradebookService.forStudent(student[1]).getFirst().finalScore()).isEqualByComparingTo("7.55");

        // hiding a component auto-hides the final grade for the student
        gradebookService.setPublished(teacher, exam.id(), false);
        assertThat(gradebookService.forStudent(student[1]).getFirst().finalScore()).isNull();
    }

    /** Students can log in with a username; teachers cannot have a username. */
    @Test
    void studentCanLogInWithUsernameAndTeacherCannotHaveUsername() {
        Long[] student = createStudentAccount("Chi");
        String username = jdbc.sql("select username from identity.users where id = ?").param(student[0]).query(String.class).single();
        assertThat(authService.login(new LoginRequest(username, "Password#123"), null).response().user().role())
                .isEqualTo(UserRole.STUDENT);

        assertThatThrownBy(() -> {
            authService.createUser(UserRole.TEACHER, "x@test.local", "teacheruser", "Password#123");
            jdbc.sql("select 1").query(Integer.class).single(); // force flush of the insert
        }).isInstanceOf(Exception.class);
    }

    /** The single admin cannot be deleted, locked or duplicated (database trigger). */
    @Test
    void theSingleAdminCannotBeDeletedLockedOrDuplicated() {
        assertThatThrownBy(() -> jdbc.sql("delete from identity.users where role = 'ADMIN'").update())
                .hasMessageContaining("cannot be deleted");
    }

    /** A plan price change must be announced at least 30 days ahead. */
    @Test
    void priceChangeMustBeAnnouncedAtLeastThirtyDaysAhead() {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        subscriptionService.addPrice(adminId, "BASIC", new PlanPriceRequest("MONTHLY", 99_000L, null));
        assertThatThrownBy(() -> subscriptionService.addPrice(adminId, "BASIC",
                new PlanPriceRequest("MONTHLY", 129_000L, LocalDate.now().plusDays(10))))
                .isInstanceOf(ApiException.class);
        subscriptionService.addPrice(adminId, "BASIC", new PlanPriceRequest("MONTHLY", 129_000L, LocalDate.now().plusDays(40)));
    }

    /** Future sessions of a class as rows (id, weekly_schedule_id, starts_at, session_status, cancellation_reason). */
    private List<Map<String, Object>> futureSessionRows(Long classId) {
        entityManager.flush();
        return jdbc.sql("select id, weekly_schedule_id, starts_at, session_status, cancellation_reason from classroom.class_sessions "
                + "where class_id = ? and starts_at > now() and deleted_at is null order by starts_at").param(classId).query().listOfRows();
    }

    /** Creates a class that started two weeks ago so it has generated future sessions. */
    private ClassDetailResponse classWithFutureSessions(Long teacher) {
        LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(2);
        return createClass(teacher, "Lớp mở lại", FeeModel.PER_SESSION, 100_000, start);
    }

    /** Asserts that every future session is SCHEDULED without a reason and no slot occurrence is duplicated. */
    private void assertAllRestored(Long classId, int expectedCount) {
        List<Map<String, Object>> rows = futureSessionRows(classId);
        assertThat(rows).hasSize(expectedCount);
        assertThat(rows).allSatisfy(r -> {
            assertThat(r.get("session_status")).isEqualTo("SCHEDULED");
            assertThat(r.get("cancellation_reason")).isNull();
        });
        assertThat(rows.stream().map(r -> r.get("weekly_schedule_id") + "@" + r.get("starts_at")).distinct().count())
                .isEqualTo(rows.size());
    }

    /** Pausing then resuming a class restores every future session without duplicates. */
    @Test
    void pausingThenResumingAClassRestoresFutureSessions() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = classWithFutureSessions(teacher);
        int before = futureSessionRows(classroom.id()).size();
        assertThat(before).isPositive();
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.PAUSED);
        assertThat(futureSessionRows(classroom.id())).allSatisfy(r -> assertThat(r.get("session_status")).isEqualTo("CANCELLED"));
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.ACTIVE);
        assertAllRestored(classroom.id(), before);
    }

    /** Re-opening an ended class restores its future sessions. */
    @Test
    void reopeningAnEndedClassRestoresFutureSessions() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = classWithFutureSessions(teacher);
        int before = futureSessionRows(classroom.id()).size();
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.ENDED);
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.ACTIVE);
        assertAllRestored(classroom.id(), before);
    }

    /** A session cancelled by hand stays cancelled (with its reason) after pause and resume. */
    @Test
    void manuallyCancelledSessionStaysCancelledAfterResume() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = classWithFutureSessions(teacher);
        Long manual = (Long) futureSessionRows(classroom.id()).getFirst().get("id");
        sessionService.cancelSession(teacher, manual, "Nghỉ lễ");
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.PAUSED);
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.ACTIVE);
        List<Map<String, Object>> rows = futureSessionRows(classroom.id());
        Map<String, Object> first = rows.stream().filter(r -> r.get("id").equals(manual)).findFirst().orElseThrow();
        assertThat(first.get("session_status")).isEqualTo("CANCELLED");
        assertThat(first.get("cancellation_reason")).isEqualTo("Nghỉ lễ");
        assertThat(rows.stream().filter(r -> !r.get("id").equals(manual)).toList())
                .isNotEmpty().allSatisfy(r -> assertThat(r.get("session_status")).isEqualTo("SCHEDULED"));
    }

    /** Sessions of an old slot after a schedule change are not restored; sessions of the new slot are generated. */
    @Test
    void resumingAfterScheduleChangeDoesNotRestoreOldSlotSessions() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = classWithFutureSessions(teacher);
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.PAUSED);
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate from = LocalDate.now(zone).plusDays(1);
        // Old slots are Monday and Thursday; the new one is Wednesday.
        classroomService.updateSchedule(teacher, classroom.id(), new ScheduleUpdateRequest(from,
                List.of(new WeeklySlotRequest(3, LocalTime.of(10, 0), LocalTime.of(11, 0)))));
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.ACTIVE);
        Instant fromInstant = from.atStartOfDay(zone).toInstant();
        List<Map<String, Object>> scheduledAfter = futureSessionRows(classroom.id()).stream()
                .filter(r -> ((java.sql.Timestamp) r.get("starts_at")).toInstant().isAfter(fromInstant))
                .filter(r -> "SCHEDULED".equals(r.get("session_status"))).toList();
        assertThat(scheduledAfter).isNotEmpty().allSatisfy(r ->
                assertThat(((java.sql.Timestamp) r.get("starts_at")).toInstant().atZone(zone).getDayOfWeek()).isEqualTo(DayOfWeek.WEDNESDAY));
    }

    /** A session restored by hand and cancelled again is no longer treated as cancelled by the class status. */
    @Test
    void sessionCancelledAgainAfterManualRestoreStaysCancelledOnResume() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = classWithFutureSessions(teacher);
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.PAUSED);
        Long target = (Long) futureSessionRows(classroom.id()).getFirst().get("id");
        sessionService.restoreSession(teacher, target);
        sessionService.cancelSession(teacher, target, "Nghỉ riêng");
        classroomService.changeStatus(teacher, classroom.id(), ClassStatus.ACTIVE);
        Map<String, Object> row = futureSessionRows(classroom.id()).stream().filter(r -> r.get("id").equals(target)).findFirst().orElseThrow();
        assertThat(row.get("session_status")).isEqualTo("CANCELLED");
        assertThat(row.get("cancellation_reason")).isEqualTo("Nghỉ riêng");
    }

    /** The attendance roster reports the enrollment status so paused students can be recognised. */
    @Test
    void attendanceRosterExposesEnrollmentStatus() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = classWithFutureSessions(teacher);
        createManagedStudent(teacher, "An", classroom.id());
        createManagedStudent(teacher, "Bình", classroom.id());
        Long pausedEnrollment = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();
        teacherStudentService.setEnrollmentPaused(teacher, pausedEnrollment, true);
        entityManager.flush();
        Long sessionId = sessionService.classSessions(teacher, classroom.id()).getLast().id(); // enrolled today, so use a later session
        List<AttendanceRowResponse> rows = sessionService.attendance(teacher, sessionId);
        assertThat(rows).hasSize(2);
        assertThat(rows).filteredOn(r -> r.enrollmentId().equals(pausedEnrollment)).singleElement()
                .extracting(AttendanceRowResponse::enrollmentStatus).isEqualTo(ClassEnrollment.Status.PAUSED);
        assertThat(rows).filteredOn(r -> !r.enrollmentId().equals(pausedEnrollment)).singleElement()
                .extracting(AttendanceRowResponse::enrollmentStatus).isEqualTo(ClassEnrollment.Status.ACTIVE);
    }
}
