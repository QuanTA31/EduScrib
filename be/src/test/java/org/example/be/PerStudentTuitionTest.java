package org.example.be;

import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassRequest;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotRequest;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.service.classroom.SessionService;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.AdjustmentRequest;
import org.example.be.dto.finance.FinanceDtos.EnrollmentTuitionResponse;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.finance.FinanceDtos.SurchargeRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionOverrideRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyRequest;
import org.example.be.entity.finance.EnrollmentSurcharge;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.PrepaidSessionPackage;
import org.example.be.service.finance.EnrollmentTuitionService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Per-student tuition: custom fee, fee increase, +/- sessions for each fee model, prepaid package balance. */
class PerStudentTuitionTest extends IntegrationTest {

    @Autowired
    private SessionService sessionService;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private EnrollmentTuitionService tuitionService;

    private final LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(3);

    /** Per-session billing uses the student's custom fee, surcharges and a removed session. */
    @Test
    void perSessionUsesCustomFeeSurchargeAndRemovedSession() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.PER_SESSION, 100_000, start);
        createManagedStudent(teacher, "An", classroom.id());
        Long enrollmentId = enrollmentOf(teacher, classroom.id());
        markPast(teacher, classroom.id(), enrollmentId, 3, SessionAttendance.Status.PRESENT);

        tuitionService.setOverride(teacher, enrollmentId, new TuitionOverrideRequest(120_000L, null, null, null));
        tuitionService.addSurcharge(teacher, enrollmentId, new SurchargeRequest(EnrollmentSurcharge.Type.FIXED_AMOUNT,
                30_000L, "Tài liệu", start, null));
        tuitionService.addAdjustment(teacher, enrollmentId, new AdjustmentRequest(-1, null, "Học chung buổi khác", LocalDate.now()));

        InvoiceResponse invoice = generate(teacher, classroom.id());
        // 3 x 120k (custom fee) - 1 x 120k (removed session) + 30k surcharge = 270k
        assertThat(invoice.totalAmount()).isEqualTo(270_000);
        assertThat(tuitionService.enrollmentTuition(teacher, enrollmentId).effectiveFeeAmount()).isEqualTo(120_000);
    }

    /** A percentage surcharge raises the monthly fee, and extra sessions on a monthly class need a unit price. */
    @Test
    void percentageSurchargeRaisesMonthlyFeeAndExtraSessionsNeedAPrice() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, start);
        createManagedStudent(teacher, "Bình", classroom.id());
        Long enrollmentId = enrollmentOf(teacher, classroom.id());

        assertThatThrownBy(() -> tuitionService.addAdjustment(teacher, enrollmentId,
                new AdjustmentRequest(2, null, "Phụ đạo", LocalDate.now()))).isInstanceOf(ApiException.class);
        tuitionService.addAdjustment(teacher, enrollmentId, new AdjustmentRequest(2, 150_000L, "Phụ đạo", LocalDate.now()));
        tuitionService.addSurcharge(teacher, enrollmentId, new SurchargeRequest(EnrollmentSurcharge.Type.PERCENTAGE,
                10L, "Kèm riêng", start, null));

        InvoiceResponse invoice = generate(teacher, classroom.id());
        // 1,000k + 2 x 150k = 1,300k, +10% = 1,430k
        assertThat(invoice.totalAmount()).isEqualTo(1_430_000);
    }

    /** A prepaid package is created when its invoice is issued and is consumed by attendance and adjustments. */
    @Test
    void prepaidPackageIsCreatedOnIssueAndConsumedByAttendanceAndAdjustments() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = classroomService.createClass(teacher, new ClassRequest("Gói", "Toán", null, null,
                null, 10, null, start, null, false, false, true,
                List.of(new WeeklySlotRequest(1, LocalTime.of(18, 0), LocalTime.of(19, 0)),
                        new WeeklySlotRequest(4, LocalTime.of(18, 0), LocalTime.of(19, 0))),
                new TuitionPolicyRequest(FeeModel.PREPAID_PACKAGE, 1_000_000L, 8, false, false, 7, null)));
        createManagedStudent(teacher, "Chi", classroom.id());
        Long enrollmentId = enrollmentOf(teacher, classroom.id());
        markPast(teacher, classroom.id(), enrollmentId, 3, SessionAttendance.Status.PRESENT);

        InvoiceResponse invoice = generate(teacher, classroom.id());
        assertThat(invoice.totalAmount()).isEqualTo(1_000_000);
        invoiceService.issue(teacher, invoice.id());

        EnrollmentTuitionResponse tuition = tuitionService.enrollmentTuition(teacher, enrollmentId);
        assertThat(tuition.prepaid().purchasedSessions()).isEqualTo(8);
        assertThat(tuition.prepaid().usedSessions()).isEqualTo(3);
        assertThat(tuition.prepaid().packages().getFirst().usedSessions()).isEqualTo(3);

        tuitionService.addAdjustment(teacher, enrollmentId, new AdjustmentRequest(2, null, "Tặng buổi", LocalDate.now()));
        tuitionService.addAdjustment(teacher, enrollmentId, new AdjustmentRequest(-1, null, "Học ngoài lịch", LocalDate.now()));
        assertThat(tuitionService.enrollmentTuition(teacher, enrollmentId).prepaid().remainingSessions()).isEqualTo(8 + 2 - 1 - 3);

        // A student with sessions left is not billed again by the period generator
        assertThat(invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(),
                LocalDate.now().plusDays(1), LocalDate.now().plusDays(30))).created()).isZero();

        invoiceService.voidInvoice(teacher, invoice.id(), "Nhầm");
        EnrollmentTuitionResponse afterVoid = tuitionService.enrollmentTuition(teacher, enrollmentId);
        assertThat(afterVoid.prepaid().purchasedSessions()).isZero();
        assertThat(afterVoid.prepaid().packages()).isEmpty();
        assertThat(PrepaidSessionPackage.Status.values()).contains(PrepaidSessionPackage.Status.CANCELLED);
    }

    /** Enrollment id of the first student on the class roster. */
    private Long enrollmentOf(Long teacher, Long classId) {
        return teacherStudentService.roster(teacher, classId).getFirst().enrollmentId();
    }

    /** Marks the first {@code count} past sessions of the class with the given status for one enrollment. */
    private void markPast(Long teacher, Long classId, Long enrollmentId, int count, SessionAttendance.Status status) {
        List<SessionResponse> past = sessionService.classSessions(teacher, classId).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).limit(count).toList();
        assertThat(past).hasSize(count);
        past.forEach(s -> sessionService.markAttendance(teacher, s.id(),
                new MarkAttendanceRequest(List.of(new AttendanceItem(enrollmentId, status, null)))));
    }

    /** Generates draft invoices for the class from the test start date to today and returns the first one. */
    private InvoiceResponse generate(Long teacher, Long classId) {
        return invoiceService.generate(teacher, new GenerateInvoicesRequest(classId, start, LocalDate.now())).invoices().getFirst();
    }
}
