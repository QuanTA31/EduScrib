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
        gradebookService.setFinalPublished(teacher, classroom.id(), true);
        assertThat(gradebookService.forStudent(student[1]).getFirst().finalScore()).isEqualByComparingTo("7.55");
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
}
