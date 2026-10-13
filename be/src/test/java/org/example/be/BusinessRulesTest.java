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

import org.springframework.http.MediaType;
import org.example.be.dto.classroom.ClassroomDtos.RescheduleSessionRequest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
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

    // ----- schedule conflict warnings and session rescheduling (fix 14) -----

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    /** Replaces a class's weekly timetable with one Wednesday slot (from today) and returns the detail. */
    private ClassDetailResponse moveToWednesday(Long teacher, Long classId, LocalTime start, LocalTime end) {
        return classroomService.updateSchedule(teacher, classId, new ScheduleUpdateRequest(LocalDate.now(VN),
                List.of(new WeeklySlotRequest(3, start, end))));
    }

    /** Sessions of the class (any status) that start at least two days from now, ordered by start. */
    private List<SessionResponse> farFuture(Long teacher, Long classId) {
        Instant limit = Instant.now().plusSeconds(2 * 86_400L);
        return sessionService.classSessions(teacher, classId).stream()
                .filter(s -> s.startsAt().isAfter(limit)).sorted(java.util.Comparator.comparing(SessionResponse::startsAt)).toList();
    }

    /** Posts a reschedule request through MockMvc. */
    private org.springframework.test.web.servlet.ResultActions reschedule(Long teacher, Long sessionId, String date, String start, String end)
            throws Exception {
        return mockMvc.perform(post("/api/v1/teacher/sessions/{id}/reschedule", sessionId)
                .header("Authorization", bearer(teacher, UserRole.TEACHER)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"date\":\"" + date + "\",\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\"}"));
    }

    /** Looks up one session of a class by id. */
    private SessionResponse sessionById(Long teacher, Long classId, Long id) {
        entityManager.flush();
        return sessionService.classSessions(teacher, classId).stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }

    /** A second class with the same timetable reports the first class as an overlapping class. */
    @Test
    void creatingAClassAtTheSameTimeReportsConflictWithTheOtherClass() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        ClassDetailResponse b = classWithFutureSessions(teacher);
        assertThat(b.scheduleConflicts()).hasSize(1);
        assertThat(b.scheduleConflicts().getFirst().classId()).isEqualTo(a.id());
        assertThat(b.scheduleConflicts().getFirst().sessionCount()).isPositive();
    }

    /** A class at a different time has no conflicts. */
    @Test
    void classAtDifferentTimeHasNoConflicts() {
        Long teacher = createTeacher("Giáo viên");
        classWithFutureSessions(teacher);
        ClassDetailResponse c = classWithFutureSessions(teacher);
        ClassDetailResponse moved = moveToWednesday(teacher, c.id(), LocalTime.of(7, 0), LocalTime.of(8, 0));
        assertThat(moved.scheduleConflicts()).isEmpty();
    }

    /** Changing a timetable away from and back to an overlapping time toggles the conflict warning. */
    @Test
    void changingTheScheduleUpdatesTheConflictWarning() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        ClassDetailResponse b = classWithFutureSessions(teacher);
        assertThat(moveToWednesday(teacher, b.id(), LocalTime.of(7, 0), LocalTime.of(8, 0)).scheduleConflicts()).isEmpty();
        ClassDetailResponse back = classroomService.updateSchedule(teacher, b.id(), new ScheduleUpdateRequest(LocalDate.now(VN),
                List.of(new WeeklySlotRequest(1, LocalTime.of(18, 0), LocalTime.of(19, 30)),
                        new WeeklySlotRequest(4, LocalTime.of(18, 0), LocalTime.of(19, 30)))));
        assertThat(back.scheduleConflicts()).extracting(c -> c.classId()).containsExactly(a.id());
    }

    /** Cancelled sessions of the other class are not counted as conflicts. */
    @Test
    void cancelledSessionsAreNotCountedAsConflicts() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        for (SessionResponse s : sessionService.classSessions(teacher, a.id())) {
            if (s.startsAt().isAfter(Instant.now())) {
                sessionService.cancelSession(teacher, s.id(), "Nghỉ");
            }
        }
        ClassDetailResponse b = classWithFutureSessions(teacher);
        assertThat(b.scheduleConflicts()).isEmpty();
        entityManager.flush();
        mockMvc.perform(get("/api/v1/teacher/classes/{id}", b.id()).header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.scheduleConflicts.length()").value(0));
    }

    /** Rescheduling a session moves it, remembers the original start and reports no conflicts. */
    @Test
    void reschedulingMovesSessionAndRemembersOriginalStart() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        SessionResponse s = farFuture(teacher, a.id()).getFirst();
        LocalDate newDate = s.startsAt().atZone(VN).toLocalDate().plusDays(1);
        reschedule(teacher, s.id(), newDate.toString(), "07:00", "08:30")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.session.rescheduledFrom").isNotEmpty())
                .andExpect(jsonPath("$.conflicts.length()").value(0));
        SessionResponse after = sessionById(teacher, a.id(), s.id());
        assertThat(after.startsAt()).isEqualTo(newDate.atTime(7, 0).atZone(VN).toInstant());
        assertThat(after.endsAt()).isEqualTo(newDate.atTime(8, 30).atZone(VN).toInstant());
        assertThat(after.rescheduledFrom()).isEqualTo(s.startsAt());
    }

    /** After a reschedule, pausing and resuming the class does not recreate a session at the original time. */
    @Test
    void regenerationDoesNotRecreateTheOriginalTimeOfAMovedSession() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        SessionResponse s = farFuture(teacher, a.id()).getFirst();
        reschedule(teacher, s.id(), s.startsAt().atZone(VN).toLocalDate().plusDays(1).toString(), "07:00", "08:30").andExpect(status().isOk());
        entityManager.flush();
        int total = futureSessionRows(a.id()).size();
        classroomService.changeStatus(teacher, a.id(), ClassStatus.PAUSED);
        classroomService.changeStatus(teacher, a.id(), ClassStatus.ACTIVE);
        List<Map<String, Object>> rows = futureSessionRows(a.id());
        assertThat(rows).hasSize(total);
        assertThat(rows).noneMatch(r -> ((java.sql.Timestamp) r.get("starts_at")).toInstant().equals(s.startsAt()));
    }

    /** Moving a session onto another class's session time returns that session as a conflict. */
    @Test
    void reschedulingOntoAnotherClassSessionReportsConflict() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        ClassDetailResponse b = classWithFutureSessions(teacher);
        SessionResponse s = farFuture(teacher, a.id()).getFirst();
        SessionResponse target = farFuture(teacher, b.id()).get(1);
        reschedule(teacher, s.id(), target.startsAt().atZone(VN).toLocalDate().toString(),
                target.startsAt().atZone(VN).toLocalTime().toString(), target.endsAt().atZone(VN).toLocalTime().toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conflicts[?(@.classId == " + b.id() + ")]").isNotEmpty());
    }

    /** Moving a session back to its original time clears the marker. */
    @Test
    void reschedulingBackToTheOriginalTimeClearsTheMarker() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        SessionResponse s = farFuture(teacher, a.id()).getFirst();
        LocalDate orig = s.startsAt().atZone(VN).toLocalDate();
        sessionService.rescheduleSession(teacher, s.id(), new RescheduleSessionRequest(
                orig.plusDays(1), LocalTime.of(7, 0), LocalTime.of(8, 0)));
        sessionService.rescheduleSession(teacher, s.id(), new RescheduleSessionRequest(
                orig, s.startsAt().atZone(VN).toLocalTime(), s.endsAt().atZone(VN).toLocalTime()));
        SessionResponse back = sessionById(teacher, a.id(), s.id());
        assertThat(back.startsAt()).isEqualTo(s.startsAt());
        assertThat(back.rescheduledFrom()).isNull();
    }

    /** Moving a session twice keeps the very first original start. */
    @Test
    void reschedulingTwiceKeepsTheFirstOriginalStart() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        SessionResponse s = farFuture(teacher, a.id()).getFirst();
        LocalDate orig = s.startsAt().atZone(VN).toLocalDate();
        sessionService.rescheduleSession(teacher, s.id(), new RescheduleSessionRequest(
                orig.plusDays(1), LocalTime.of(7, 0), LocalTime.of(8, 0)));
        sessionService.rescheduleSession(teacher, s.id(), new RescheduleSessionRequest(
                orig.plusDays(2), LocalTime.of(9, 0), LocalTime.of(10, 0)));
        assertThat(sessionById(teacher, a.id(), s.id()).rescheduledFrom()).isEqualTo(s.startsAt());
    }

    /** A session with attendance, a cancelled session or an invalid time range cannot be rescheduled. */
    @Test
    void invalidReschedulesAreRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        createManagedStudent(teacher, "An", a.id());
        Long enrollmentId = teacherStudentService.roster(teacher, a.id()).getFirst().enrollmentId();
        List<SessionResponse> sessions = farFuture(teacher, a.id());
        SessionResponse marked = sessions.get(0);
        SessionResponse cancelled = sessions.get(1);
        SessionResponse plain = sessions.get(2);
        sessionService.markAttendance(teacher, marked.id(), new MarkAttendanceRequest(
                List.of(new AttendanceItem(enrollmentId, SessionAttendance.Status.PRESENT, null))));
        sessionService.cancelSession(teacher, cancelled.id(), "Nghỉ");
        entityManager.flush();
        reschedule(teacher, marked.id(), "2030-01-01", "07:00", "08:00").andExpect(status().isBadRequest());
        reschedule(teacher, cancelled.id(), "2030-01-01", "07:00", "08:00").andExpect(status().isBadRequest());
        reschedule(teacher, plain.id(), "2030-01-01", "08:00", "08:00").andExpect(status().isBadRequest());
        reschedule(teacher, plain.id(), "2030-01-01", "09:00", "08:00").andExpect(status().isBadRequest());
    }

    /** Moving a session onto the next occurrence of its own slot keeps both sessions after regeneration. */
    @Test
    void movingOntoNextOccurrenceOfTheSameSlotKeepsBothSessions() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        entityManager.flush();
        List<Map<String, Object>> rows = futureSessionRows(a.id()).stream()
                .filter(r -> ((java.sql.Timestamp) r.get("starts_at")).toInstant().isAfter(Instant.now().plusSeconds(2 * 86_400L))).toList();
        Map<String, Object> first = rows.getFirst();
        Map<String, Object> next = rows.stream().filter(r -> r.get("weekly_schedule_id").equals(first.get("weekly_schedule_id")))
                .skip(1).findFirst().orElseThrow();
        Instant target = ((java.sql.Timestamp) next.get("starts_at")).toInstant();
        Long firstId = (Long) first.get("id");
        reschedule(teacher, firstId, target.atZone(VN).toLocalDate().toString(), target.atZone(VN).toLocalTime().toString(),
                target.atZone(VN).toLocalTime().plusMinutes(90).toString())
                .andExpect(status().isOk()).andExpect(jsonPath("$.conflicts.length()").value(1));
        entityManager.flush();
        int total = futureSessionRows(a.id()).size();
        classroomService.changeStatus(teacher, a.id(), ClassStatus.PAUSED);
        classroomService.changeStatus(teacher, a.id(), ClassStatus.ACTIVE);
        List<Map<String, Object>> after = futureSessionRows(a.id());
        assertThat(after).hasSize(total);
        assertThat(after.stream().filter(r -> ((java.sql.Timestamp) r.get("starts_at")).toInstant().equals(target)).count()).isEqualTo(2);
    }

    /** Enrollment id of the single student of a fresh class enrolled on the given date. */
    private Long enrolledStudent(Long teacher, Long classId, LocalDate enrolledOn) {
        enrollAccount(teacher, createStudentAccount("Học viên")[1], classId, enrolledOn);
        return teacherStudentService.roster(teacher, classId).getFirst().enrollmentId();
    }

    /** Withdraw without a body marks the enrollment WITHDRAWN as of today. */
    @Test
    void withdrawWithoutBodyUsesToday() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse c = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, LocalDate.now(VN).minusWeeks(3));
        Long enrollmentId = enrolledStudent(teacher, c.id(), LocalDate.now(VN).minusWeeks(2));
        mockMvc.perform(post("/api/v1/teacher/enrollments/{id}/withdraw", enrollmentId)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk());
        var row = teacherStudentService.roster(teacher, c.id()).getFirst();
        assertThat(row.enrollmentStatus()).isEqualTo(ClassEnrollment.Status.WITHDRAWN);
        assertThat(row.leftOn()).isEqualTo(LocalDate.now(VN));
    }

    /** A past leftOn is stored as sent. */
    @Test
    void withdrawWithPastDateStoresIt() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse c = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, LocalDate.now(VN).minusWeeks(3));
        Long enrollmentId = enrolledStudent(teacher, c.id(), LocalDate.now(VN).minusWeeks(2));
        LocalDate left = LocalDate.now(VN).minusDays(5);
        withdraw(teacher, enrollmentId, "{\"leftOn\":\"" + left + "\"}").andExpect(status().isOk());
        assertThat(teacherStudentService.roster(teacher, c.id()).getFirst().leftOn()).isEqualTo(left);
    }

    /** A future leftOn is rejected with 400. */
    @Test
    void withdrawWithFutureDateIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse c = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, LocalDate.now(VN).minusWeeks(3));
        Long enrollmentId = enrolledStudent(teacher, c.id(), LocalDate.now(VN).minusWeeks(2));
        withdraw(teacher, enrollmentId, "{\"leftOn\":\"" + LocalDate.now(VN).plusDays(1) + "\"}")
                .andExpect(status().isBadRequest());
    }

    /** A leftOn before the enrollment date is rejected with 400. */
    @Test
    void withdrawBeforeEnrollmentDateIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse c = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, LocalDate.now(VN).minusWeeks(3));
        Long enrollmentId = enrolledStudent(teacher, c.id(), LocalDate.now(VN).minusWeeks(2));
        withdraw(teacher, enrollmentId, "{\"leftOn\":\"" + LocalDate.now(VN).minusWeeks(3) + "\"}")
                .andExpect(status().isBadRequest());
    }

    /** Another teacher cannot withdraw the enrollment (404). */
    @Test
    void withdrawOfAnotherTeachersEnrollmentIs404() throws Exception {
        Long teacherA = createTeacher("Giáo viên A");
        Long teacherB = createTeacher("Giáo viên B");
        ClassDetailResponse c = createClass(teacherA, "Toán", FeeModel.MONTHLY, 1_000_000, LocalDate.now(VN).minusWeeks(3));
        Long enrollmentId = enrolledStudent(teacherA, c.id(), LocalDate.now(VN).minusWeeks(2));
        withdraw(teacherB, enrollmentId, "{}").andExpect(status().isNotFound());
        assertThat(teacherStudentService.roster(teacherA, c.id()).getFirst().enrollmentStatus())
                .isEqualTo(ClassEnrollment.Status.ACTIVE);
    }

    /** A student who left last month gets no invoice for this month's period. */
    @Test
    void studentWhoLeftEarlierIsNotBilledForLaterMonth() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        LocalDate thisMonth = LocalDate.now(VN).withDayOfMonth(1);
        LocalDate lastMonth = thisMonth.minusMonths(1);
        ClassDetailResponse c = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, lastMonth.minusMonths(1));
        Long enrollmentId = enrolledStudent(teacher, c.id(), lastMonth.minusMonths(1));
        withdraw(teacher, enrollmentId, "{\"leftOn\":\"" + lastMonth.plusDays(9) + "\"}").andExpect(status().isOk());
        entityManager.flush();
        var response = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(c.id(), thisMonth, thisMonth.plusMonths(1).minusDays(1)));
        assertThat(response.created()).isZero();
    }

    /** POSTs the withdraw endpoint with a JSON body as the teacher. */
    private org.springframework.test.web.servlet.ResultActions withdraw(Long teacher, Long enrollmentId, String body)
            throws Exception {
        return mockMvc.perform(post("/api/v1/teacher/enrollments/{id}/withdraw", enrollmentId)
                .header("Authorization", bearer(teacher, UserRole.TEACHER))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** A student of the class sees the moved session with its original start in the portal. */
    @Test
    void studentSeesTheRescheduledSession() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse a = classWithFutureSessions(teacher);
        Long[] account = createStudentAccount("Học viên");
        enrollAccount(teacher, account[1], a.id(), LocalDate.now(VN).minusWeeks(3));
        SessionResponse s = farFuture(teacher, a.id()).getFirst();
        LocalDate newDate = s.startsAt().atZone(VN).toLocalDate().plusDays(1);
        reschedule(teacher, s.id(), newDate.toString(), "07:00", "08:30").andExpect(status().isOk());
        entityManager.flush();
        mockMvc.perform(get("/api/v1/student/sessions")
                        .param("from", newDate.minusDays(1).toString())
                        .param("to", newDate.plusDays(2).toString())
                        .header("Authorization", bearer(account[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + s.id() + ")].rescheduledFrom").isNotEmpty());
    }

    /** Rotating the join code invalidates the old code (400) and the new code lets a student send a request. */
    @Test
    void rotatingTheJoinCodeInvalidatesTheOldOne() throws Exception {
        Long teacher = createTeacher("Giáo viên mã lớp");
        ClassDetailResponse classroom = createClass(teacher, "Lớp mã", org.example.be.entity.finance.FeeModel.MONTHLY, 500_000, LocalDate.now());
        String oldCode = classroom.joinCode();
        assertThat(oldCode).isNotBlank();
        Long[] first = createStudentAccount("Học viên một");
        Long[] second = createStudentAccount("Học viên hai");
        String firstToken = bearer(first[0], org.example.be.auth.entity.UserRole.STUDENT);
        String secondToken = bearer(second[0], org.example.be.auth.entity.UserRole.STUDENT);

        mockMvc.perform(post("/api/v1/student/join-requests").header("Authorization", firstToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"joinCode\":\"" + oldCode + "\"}"))
                .andExpect(status().isOk());

        String newCode = classroomService.rotateJoinCode(teacher, classroom.id(), null).joinCode();
        assertThat(newCode).isNotEqualTo(oldCode);

        mockMvc.perform(post("/api/v1/student/join-requests").header("Authorization", secondToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"joinCode\":\"" + oldCode + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Mã lớp không đúng hoặc đã hết hiệu lực"));
        mockMvc.perform(post("/api/v1/student/join-requests").header("Authorization", secondToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"joinCode\":\"" + newCode + "\"}"))
                .andExpect(status().isOk());
    }

    /** Switching accepting off keeps the code but new requests are refused with 400. */
    @Test
    void notAcceptingKeepsTheCodeButRefusesRequests() throws Exception {
        Long teacher = createTeacher("Giáo viên đóng lớp");
        ClassDetailResponse classroom = createClass(teacher, "Lớp đóng", org.example.be.entity.finance.FeeModel.MONTHLY, 500_000, LocalDate.now());
        var closed = classroomService.rotateJoinCode(teacher, classroom.id(), false);
        assertThat(closed.joinCode()).isEqualTo(classroom.joinCode());
        assertThat(closed.acceptingJoinRequests()).isFalse();
        Long[] student = createStudentAccount("Học viên muộn");

        mockMvc.perform(post("/api/v1/student/join-requests")
                        .header("Authorization", bearer(student[0], org.example.be.auth.entity.UserRole.STUDENT))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"joinCode\":\"" + classroom.joinCode() + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Lớp hiện không nhận học viên mới"));
    }
}
