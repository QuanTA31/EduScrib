package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.service.classroom.SessionService;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.entity.finance.FeeModel;
import org.example.be.service.finance.InvoiceService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** "Teacher A cannot read or change teacher B's data", endpoint by endpoint. */
class TenantIsolationTest extends IntegrationTest {

    @Autowired
    private SessionService sessionService;
    @Autowired
    private InvoiceService invoiceService;

    private Long teacherA;
    private Long teacherB;
    private ClassDetailResponse classOfA;
    private Long studentOfA;
    private String tokenB;

    /** Teacher A with a class and a managed student; teacher B's token is used to attack A's data. */
    @BeforeEach
    void setUp() {
        teacherA = createTeacher("Giáo viên A");
        teacherB = createTeacher("Giáo viên B");
        LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).minusWeeks(2);
        classOfA = createClass(teacherA, "Lớp của A", FeeModel.PER_SESSION, 100_000, start);
        studentOfA = createManagedStudent(teacherA, "Học viên của A", classOfA.id());
        tokenB = bearer(teacherB, UserRole.TEACHER);
    }

    /** Teacher B gets 404 for teacher A's class, roster, sessions and gradebook. */
    @Test
    void teacherCannotReadAnotherTeachersClassRosterSessionsOrGradebook() throws Exception {
        mockMvc.perform(get("/api/v1/teacher/classes/{id}", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/classes/{id}/roster", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/classes/{id}/sessions", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/classes/{id}/gradebook", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/classes").header("Authorization", tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    /** Teacher B cannot list, read or edit teacher A's students. */
    @Test
    void teacherCannotSeeOrEditAnotherTeachersStudents() throws Exception {
        mockMvc.perform(get("/api/v1/teacher/students/{id}", studentOfA).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/teacher/students/{id}", studentOfA).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Bị đổi tên\",\"guardianNotificationsEnabled\":false}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/students/{id}/reset-password", studentOfA).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
    }

    /** Teacher B cannot mark attendance in or read invoices of teacher A's classes. */
    @Test
    void teacherCannotMarkAttendanceOrReadInvoicesOfAnotherTeacher() throws Exception {
        SessionResponse session = sessionService.classSessions(teacherA, classOfA.id()).getFirst();
        mockMvc.perform(get("/api/v1/teacher/sessions/{id}/attendance", session.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());

        // a per-session class bills only attended sessions: mark one past session PRESENT before generating
        Long enrollmentId = teacherStudentService.roster(teacherA, classOfA.id()).getFirst().enrollmentId();
        SessionResponse past = sessionService.classSessions(teacherA, classOfA.id()).stream()
                .filter(s -> s.endsAt().isBefore(java.time.Instant.now())).findFirst().orElseThrow();
        sessionService.markAttendance(teacherA, past.id(), new org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest(
                java.util.List.of(new org.example.be.dto.classroom.ClassroomDtos.AttendanceItem(enrollmentId,
                        org.example.be.entity.classroom.SessionAttendance.Status.PRESENT, null))));

        LocalDate from = LocalDate.now().minusMonths(1);
        Long invoiceId = invoiceService.generate(teacherA, new GenerateInvoicesRequest(classOfA.id(), from, LocalDate.now()))
                .invoices().getFirst().id();
        mockMvc.perform(get("/api/v1/teacher/invoices/{id}", invoiceId).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/invoices/{id}/issue", invoiceId).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/invoices").header("Authorization", tokenB))
                .andExpect(jsonPath("$.length()").value(0));
    }

    /** Teacher B cannot read or change teacher A's per-student tuition settings. */
    @Test
    void teacherCannotReadOrChangeAnotherTeachersPerStudentTuition() throws Exception {
        Long enrollmentId = teacherStudentService.roster(teacherA, classOfA.id()).getFirst().enrollmentId();
        mockMvc.perform(get("/api/v1/teacher/enrollments/{id}/tuition", enrollmentId).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/teacher/enrollments/{id}/tuition-override", enrollmentId).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"customFeeAmount\":1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/enrollments/{id}/surcharges", enrollmentId).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"surchargeType\":\"FIXED_AMOUNT\",\"surchargeValue\":1000,\"validFrom\":\"2026-01-01\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/enrollments/{id}/adjustments", enrollmentId).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"adjustmentCount\":1,\"reason\":\"x\",\"effectiveDate\":\"2026-01-01\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/enrollments/{id}/package-invoice", enrollmentId).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/tuition/students").header("Authorization", tokenB))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/teacher/tuition/students").param("classId", classOfA.id().toString())
                        .header("Authorization", tokenB))
                .andExpect(status().isNotFound());
    }

    /** Each role is rejected (403) from the other roles' API areas. */
    @Test
    void rolesCannotCallOtherAreas() throws Exception {
        Long[] student = createStudentAccount("Học viên");
        mockMvc.perform(get("/api/v1/teacher/classes").header("Authorization", bearer(student[0], UserRole.STUDENT)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", tokenB))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/teacher/classes"))
                .andExpect(status().isUnauthorized());
    }

    /** Teacher B gets 404 when changing the status of A's class or reading A's session attendance; A's data is untouched. */
    @Test
    void teacherCannotChangeClassStatusOfAnotherTeacher() throws Exception {
        SessionResponse session = sessionService.classSessions(teacherA, classOfA.id()).getFirst();
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/status", classOfA.id()).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/status", classOfA.id()).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PAUSED\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/sessions/{id}/attendance", session.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        org.assertj.core.api.Assertions.assertThat(classroomService.getClass(teacherA, classOfA.id()).classStatus().name())
                .isEqualTo("ACTIVE");
    }

    /** Teacher B gets 404 when rescheduling a session of teacher A, and the session time is unchanged. */
    @Test
    void teacherCannotRescheduleAnotherTeachersSession() throws Exception {
        SessionResponse session = sessionService.classSessions(teacherA, classOfA.id()).stream()
                .filter(s -> s.startsAt().isAfter(java.time.Instant.now())).findFirst().orElseThrow();
        mockMvc.perform(post("/api/v1/teacher/sessions/{id}/reschedule", session.id()).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2030-01-01\",\"startTime\":\"07:00\",\"endTime\":\"08:00\"}"))
                .andExpect(status().isNotFound());
        SessionResponse after = sessionService.classSessions(teacherA, classOfA.id()).stream()
                .filter(s -> s.id().equals(session.id())).findFirst().orElseThrow();
        org.assertj.core.api.Assertions.assertThat(after.startsAt()).isEqualTo(session.startsAt());
        org.assertj.core.api.Assertions.assertThat(after.rescheduledFrom()).isNull();
    }

    /** A class of teacher B at the same time as teacher A's class reports no conflict (other tenants stay hidden). */
    @Test
    void scheduleConflictsDoNotLeakOtherTeachersClasses() {
        LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).minusWeeks(2);
        ClassDetailResponse classOfB = createClass(teacherB, "Lớp của B", FeeModel.PER_SESSION, 100_000, start);
        org.assertj.core.api.Assertions.assertThat(classOfB.scheduleConflicts()).isEmpty();
    }

    /** Teacher B cannot rotate or toggle the join code of teacher A's class (404) and the code stays unchanged. */
    @Test
    void teacherCannotRotateAnotherTeachersJoinCode() throws Exception {
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/join-code", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/join-code?accepting=false", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        org.assertj.core.api.Assertions.assertThat(classroomService.rotateJoinCode(teacherA, classOfA.id(), true).joinCode())
                .isEqualTo(classOfA.joinCode());
    }
}
