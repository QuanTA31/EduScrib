package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassRequest;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotRequest;
import org.example.be.dto.finance.FinanceDtos.AdjustmentRequest;
import org.example.be.dto.finance.FinanceDtos.BankAccountRequest;
import org.example.be.dto.finance.FinanceDtos.DiscountRequest;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceLineRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceLineResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.finance.FinanceDtos.PaymentRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyRequest;
import org.example.be.dto.finance.FinanceDtos.UpdateDraftRequest;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionInvoiceLine;
import org.example.be.entity.finance.TuitionPayment;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.exception.ApiException;
import org.example.be.repository.finance.SessionCountAdjustmentRepository;
import org.example.be.repository.finance.TeacherBankAccountRepository;
import org.example.be.repository.finance.TuitionInvoiceRepository;
import org.example.be.service.classroom.SessionService;
import org.example.be.service.finance.ClassDiscountService;
import org.example.be.service.finance.EnrollmentTuitionService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Invoice rules of fix batch 1 / package 02: payment date, early discount lifecycle, generation skips, draft edits. */
class InvoiceRulesTest extends IntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private SessionService sessionService;
    @Autowired
    private EnrollmentTuitionService tuitionService;
    @Autowired
    private ClassDiscountService classDiscountService;
    @Autowired
    private TuitionInvoiceRepository invoiceRepository;
    @Autowired
    private SessionCountAdjustmentRepository adjustmentRepository;
    @Autowired
    private TeacherBankAccountRepository bankAccountRepository;

    private final LocalDate first = LocalDate.now(ZONE).withDayOfMonth(1);
    private final LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(3);

    /** A payment dated in the future is rejected and nothing is recorded. */
    @Test
    void futurePaymentDateIsRejected() {
        Long teacher = createTeacher("Giáo viên");
        InvoiceResponse invoice = issuedEarlyDiscountInvoice(teacher);
        assertThatThrownBy(() -> invoiceService.recordPayment(teacher, invoice.id(), new PaymentRequest(100_000L,
                Instant.now().plus(Duration.ofDays(1)), TuitionPayment.Method.CASH, null, null)))
                .isInstanceOf(ApiException.class).hasMessageContaining("Ngày thu không được ở tương lai");
        assertThat(invoiceService.get(teacher, invoice.id()).payments()).isEmpty();
    }

    /** A payment made in time earns the discount and keeps the date that was sent; one after the deadline does not. */
    @Test
    void paymentDateDecidesTheEarlyDiscount() {
        Long teacher = createTeacher("Giáo viên");
        InvoiceResponse invoice = issuedEarlyDiscountInvoice(teacher);
        Instant paidAt = Instant.now().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS);
        InvoiceResponse paid = invoiceService.recordPayment(teacher, invoice.id(), new PaymentRequest(900_000L, paidAt,
                TuitionPayment.Method.CASH, null, null));
        assertThat(paid.status()).isEqualTo(TuitionInvoice.Status.PAID);
        assertThat(paid.lines()).anyMatch(l -> l.description().startsWith("Ưu đãi đóng sớm"));
        assertThat(paid.payments().getFirst().paidAt()).isEqualTo(paidAt);

        Long teacher2 = createTeacher("Giáo viên 2");
        InvoiceResponse late = issuedEarlyDiscountInvoice(teacher2);
        TuitionInvoice entity = invoiceRepository.findById(late.id()).orElseThrow();
        entity.setEarlyDiscountUntil(LocalDate.now(ZONE).minusDays(1));
        invoiceRepository.flush();
        InvoiceResponse partial = invoiceService.recordPayment(teacher2, late.id(), new PaymentRequest(900_000L,
                Instant.now().minus(Duration.ofMinutes(1)), TuitionPayment.Method.CASH, null, null));
        assertThat(partial.status()).isEqualTo(TuitionInvoice.Status.PARTIALLY_PAID);
        assertThat(partial.lines()).noneMatch(l -> l.description().startsWith("Ưu đãi đóng sớm"));
    }

    /** Voiding the payment that triggered the discount removes the line and restores the offer; paying again applies it once. */
    @Test
    void voidingPaymentRemovesDiscountAndPayingAgainAppliesItOnce() {
        Long teacher = createTeacher("Giáo viên");
        InvoiceResponse invoice = issuedEarlyDiscountInvoice(teacher);
        InvoiceResponse paid = invoiceService.recordPayment(teacher, invoice.id(), new PaymentRequest(900_000L, null,
                TuitionPayment.Method.CASH, null, null));
        assertThat(paid.totalAmount()).isEqualTo(900_000);

        InvoiceResponse voided = invoiceService.voidPayment(teacher, invoice.id(), paid.payments().getFirst().id(), "Nhầm");
        assertThat(voided.lines()).noneMatch(l -> l.description().startsWith("Ưu đãi đóng sớm"));
        assertThat(voided.totalAmount()).isEqualTo(1_000_000);
        assertThat(voided.discountAmount()).isZero();
        assertThat(voided.status()).isEqualTo(TuitionInvoice.Status.ISSUED);
        assertThat(voided.earlyDiscountUntil()).isNotNull();
        assertThat(voided.earlyPayableAmount()).isEqualTo(900_000L);

        InvoiceResponse again = invoiceService.recordPayment(teacher, invoice.id(), new PaymentRequest(900_000L, null,
                TuitionPayment.Method.CASH, null, null));
        assertThat(again.status()).isEqualTo(TuitionInvoice.Status.PAID);
        assertThat(again.lines().stream().filter(l -> l.description().startsWith("Ưu đãi đóng sớm"))).hasSize(1);
    }

    /** Voiding the first of two payments removes the discount that the second one triggered. */
    @Test
    void voidingTheFirstOfTwoPaymentsRemovesTheDiscount() {
        Long teacher = createTeacher("Giáo viên");
        InvoiceResponse invoice = issuedEarlyDiscountInvoice(teacher);
        invoiceService.recordPayment(teacher, invoice.id(), new PaymentRequest(500_000L, null,
                TuitionPayment.Method.CASH, null, null));
        InvoiceResponse paid = invoiceService.recordPayment(teacher, invoice.id(), new PaymentRequest(400_000L, null,
                TuitionPayment.Method.CASH, null, null));
        assertThat(paid.status()).isEqualTo(TuitionInvoice.Status.PAID);
        Long firstPayment = paid.payments().stream().filter(p -> p.amount() == 500_000).findFirst().orElseThrow().id();

        InvoiceResponse voided = invoiceService.voidPayment(teacher, invoice.id(), firstPayment, "Nhầm");
        assertThat(voided.lines()).noneMatch(l -> l.description().startsWith("Ưu đãi đóng sớm"));
        assertThat(voided.status()).isEqualTo(TuitionInvoice.Status.PARTIALLY_PAID);
        assertThat(voided.remainingAmount()).isEqualTo(1_000_000 - 400_000);
    }

    /** A paused student is skipped (counted) while the other gets a draft. */
    @Test
    void pausedStudentIsSkippedWhenGenerating() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        createManagedStudent(teacher, "An", classroom.id());
        createManagedStudent(teacher, "Bình", classroom.id());
        Long enrollmentId = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();
        teacherStudentService.setEnrollmentPaused(teacher, enrollmentId, true);

        GenerateInvoicesResponse response = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), first, first.plusMonths(1).minusDays(1)));
        assertThat(response.created()).isEqualTo(1);
        assertThat(response.skippedPaused()).isEqualTo(1);
        assertThat(response.skipped()).isEqualTo(1);
    }

    /** Per-session classes bill only students with charged attendance (or an unbilled adjustment). */
    @Test
    void perSessionClassSkipsStudentsWithNothingToBill() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.PER_SESSION, 100_000, start);
        createManagedStudent(teacher, "An", classroom.id());
        createManagedStudent(teacher, "Bình", classroom.id());
        Long attended = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();
        markPast(teacher, classroom.id(), attended);

        GenerateInvoicesResponse response = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), start, LocalDate.now()));
        assertThat(response.created()).isEqualTo(1);
        assertThat(response.invoices().getFirst().enrollmentId()).isEqualTo(attended);
        assertThat(response.skippedNoCharge()).isEqualTo(1);

        // an unbilled "+1 session" adjustment is enough to get an invoice
        Long other = teacherStudentService.roster(teacher, classroom.id()).stream()
                .filter(r -> !r.enrollmentId().equals(attended)).findFirst().orElseThrow().enrollmentId();
        tuitionService.addAdjustment(teacher, other, new AdjustmentRequest(1, null, "Học bù", LocalDate.now()));
        GenerateInvoicesResponse second = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), start, LocalDate.now()));
        assertThat(second.created()).isEqualTo(1);
        assertThat(second.invoices().getFirst().enrollmentId()).isEqualTo(other);
        assertThat(second.invoices().getFirst().totalAmount()).isEqualTo(100_000);
    }

    /** A class without students produces nothing and skips nothing. */
    @Test
    void emptyClassGeneratesNothing() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Trống", FeeModel.MONTHLY, 1_000_000, first);
        GenerateInvoicesResponse response = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), first, first.plusMonths(1).minusDays(1)));
        assertThat(response.created()).isZero();
        assertThat(response.skipped()).isZero();
    }

    /** An overlapping period is skipped as existing, but a voided invoice no longer blocks it. */
    @Test
    void overlappingPeriodIsSkippedUntilTheInvoiceIsVoided() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        createManagedStudent(teacher, "An", classroom.id());
        LocalDate end = first.plusMonths(1).minusDays(1);
        GenerateInvoicesResponse one = invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(), first, end));
        assertThat(one.created()).isEqualTo(1);

        LocalDate from = first.plusDays(14);
        LocalDate to = first.plusMonths(1).plusDays(13);
        GenerateInvoicesResponse two = invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(), from, to));
        assertThat(two.created()).isZero();
        assertThat(two.skippedExisting()).isEqualTo(1);

        invoiceService.issue(teacher, one.invoices().getFirst().id());
        invoiceService.voidInvoice(teacher, one.invoices().getFirst().id(), "Nhầm kỳ");
        assertThat(invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(), from, to)).created()).isEqualTo(1);
    }

    /** Editing a draft with line ids keeps the adjustment link; dropping the line releases the adjustment. */
    @Test
    void draftEditKeepsOrReleasesAdjustmentLinks() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.PER_SESSION, 100_000, start);
        createManagedStudent(teacher, "An", classroom.id());
        Long enrollmentId = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();
        Long adjustmentId = tuitionService.addAdjustment(teacher, enrollmentId,
                new AdjustmentRequest(1, null, "Học bù", LocalDate.now())).id();
        InvoiceResponse draft0 = invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(), start, LocalDate.now()))
                .invoices().getFirst();
        InvoiceResponse draft = invoiceService.get(teacher, draft0.id());
        assertThat(draft.lines()).anyMatch(l -> l.lineType() == TuitionInvoiceLine.Type.SESSION_ADJUSTMENT);

        List<InvoiceLineRequest> withIds = draft.lines().stream().map(l -> new InvoiceLineRequest(l.lineType(),
                l.description() + " (sửa)", l.quantity(), l.unitAmount(), l.id())).toList();
        invoiceService.updateDraft(teacher, draft.id(), new UpdateDraftRequest(withIds, null));
        assertThatThrownBy(() -> tuitionService.removeAdjustment(teacher, adjustmentId))
                .isInstanceOf(ApiException.class).hasMessageContaining("đã được tính vào phiếu");

        List<InvoiceLineRequest> withoutAdjustment = draft.lines().stream()
                .filter(l -> l.lineType() != TuitionInvoiceLine.Type.SESSION_ADJUSTMENT)
                .map(l -> new InvoiceLineRequest(l.lineType(), l.description(), l.quantity(), l.unitAmount(), null)).toList();
        List<InvoiceLineRequest> replaced = new java.util.ArrayList<>(withoutAdjustment);
        replaced.add(new InvoiceLineRequest(TuitionInvoiceLine.Type.OTHER, "Khoản khác", 1, 5_000L));
        invoiceService.updateDraft(teacher, draft.id(), new UpdateDraftRequest(replaced, null));
        assertThat(adjustmentRepository.findById(adjustmentId).orElseThrow().getAppliedToInvoiceId()).isNull();
        tuitionService.removeAdjustment(teacher, adjustmentId);
    }

    /** A line id that belongs to another invoice (same teacher) is rejected. */
    @Test
    void draftEditRejectsLineIdOfAnotherInvoice() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        createManagedStudent(teacher, "An", classroom.id());
        createManagedStudent(teacher, "Bình", classroom.id());
        List<InvoiceResponse> drafts = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), first, first.plusMonths(1).minusDays(1))).invoices();
        InvoiceLineResponse foreign = invoiceService.get(teacher, drafts.get(1).id()).lines().getFirst();
        UpdateDraftRequest request = new UpdateDraftRequest(List.of(new InvoiceLineRequest(foreign.lineType(), "x", 1,
                1_000L, foreign.id())), null);
        assertThatThrownBy(() -> invoiceService.updateDraft(teacher, drafts.getFirst().id(), request))
                .isInstanceOf(ApiException.class).hasMessageContaining("Dòng phiếu không hợp lệ");
    }

    /** Free sessions are refused on monthly and package classes and accepted on per-session classes. */
    @Test
    void freeSessionsOnlyForPerSessionClasses() {
        Long teacher = createTeacher("Giáo viên");
        DiscountRequest free = new DiscountRequest(EnrollmentDiscount.Type.FREE_SESSIONS, 1L, "Tặng", start, null);

        ClassDetailResponse monthly = createClass(teacher, "Tháng", FeeModel.MONTHLY, 1_000_000, start);
        createManagedStudent(teacher, "An", monthly.id());
        Long monthlyEnrollment = teacherStudentService.roster(teacher, monthly.id()).getFirst().enrollmentId();
        assertThatThrownBy(() -> tuitionService.addDiscount(teacher, monthlyEnrollment, free))
                .isInstanceOf(ApiException.class).hasMessageContaining("theo tháng");
        assertThatThrownBy(() -> classDiscountService.add(teacher, monthly.id(), free))
                .isInstanceOf(ApiException.class).hasMessageContaining("theo tháng");

        ClassDetailResponse prepaid = classroomService.createClass(teacher, new ClassRequest("Gói", "Toán", null, null,
                null, 10, null, start, null, false, false, true,
                List.of(new WeeklySlotRequest(1, LocalTime.of(18, 0), LocalTime.of(19, 0))),
                new TuitionPolicyRequest(FeeModel.PREPAID_PACKAGE, 1_000_000L, 8, false, false, 7, null)));
        createManagedStudent(teacher, "Bình", prepaid.id());
        Long prepaidEnrollment = teacherStudentService.roster(teacher, prepaid.id()).getFirst().enrollmentId();
        assertThatThrownBy(() -> tuitionService.addDiscount(teacher, prepaidEnrollment, free))
                .isInstanceOf(ApiException.class).hasMessageContaining("theo gói");
        assertThatThrownBy(() -> classDiscountService.add(teacher, prepaid.id(), free))
                .isInstanceOf(ApiException.class).hasMessageContaining("theo gói");

        ClassDetailResponse perSession = createClass(teacher, "Buổi", FeeModel.PER_SESSION, 100_000, start);
        createManagedStudent(teacher, "Chi", perSession.id());
        Long perSessionEnrollment = teacherStudentService.roster(teacher, perSession.id()).getFirst().enrollmentId();
        assertThat(tuitionService.addDiscount(teacher, perSessionEnrollment, free).id()).isNotNull();
        assertThat(classDiscountService.add(teacher, perSession.id(), free).id()).isNotNull();
    }

    /** FE-old JSON without line ids still updates a draft. */
    @Test
    void draftUpdateJsonWithoutLineIdsStillWorks() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        createManagedStudent(teacher, "An", classroom.id());
        InvoiceResponse draft = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), first, first.plusMonths(1).minusDays(1))).invoices().getFirst();
        mockMvc.perform(put("/api/v1/teacher/invoices/{id}", draft.id()).header("Authorization", bearer(teacher, UserRole.TEACHER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[{\"lineType\":\"OTHER\",\"description\":\"Học phí\",\"quantity\":1,\"unitAmount\":500000}]}"))
                .andExpect(status().isOk());
    }

    /** Teacher B gets 404 for voiding A's payment, editing A's draft and recording a payment on A's invoice. */
    @Test
    void anotherTeacherCannotVoidPaymentEditDraftOrPay() throws Exception {
        Long teacherA = createTeacher("Giáo viên A");
        String tokenB = bearer(createTeacher("Giáo viên B"), UserRole.TEACHER);
        InvoiceResponse issued = issuedEarlyDiscountInvoice(teacherA);
        InvoiceResponse paid = invoiceService.recordPayment(teacherA, issued.id(), new PaymentRequest(500_000L, null,
                TuitionPayment.Method.CASH, null, null));
        Long paymentId = paid.payments().getFirst().id();

        mockMvc.perform(post("/api/v1/teacher/invoices/{id}/payments/{pid}/void", issued.id(), paymentId)
                        .header("Authorization", tokenB).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/invoices/{id}/payments", issued.id()).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1000,\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isNotFound());

        ClassDetailResponse classroom = createClass(teacherA, "Nháp", FeeModel.MONTHLY, 1_000_000, first);
        createManagedStudent(teacherA, "An", classroom.id());
        InvoiceResponse draft = invoiceService.generate(teacherA,
                new GenerateInvoicesRequest(classroom.id(), first, first.plusMonths(1).minusDays(1))).invoices().getFirst();
        mockMvc.perform(put("/api/v1/teacher/invoices/{id}", draft.id()).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[{\"lineType\":\"OTHER\",\"description\":\"x\",\"quantity\":1,\"unitAmount\":1}]}"))
                .andExpect(status().isNotFound());

        InvoiceResponse after = invoiceService.get(teacherA, issued.id());
        assertThat(after.payments()).hasSize(1);
        assertThat(invoiceService.get(teacherA, draft.id()).totalAmount()).isEqualTo(1_000_000);
    }

    /** A student sees the default bank account as payee on an issued invoice, with the same account as the VietQR code. */
    @Test
    void studentInvoiceCarriesDefaultPayee() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        tuitionService.addBankAccount(teacher, new BankAccountRequest("970436", "Vietcombank", "0123456789", "Nguyen Van A", true));
        Long[] student = createStudentAccount("Học viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        Long invoiceId = issuedMonthlyInvoice(teacher, student[1], classroom.id());

        mockMvc.perform(get("/api/v1/student/invoices").header("Authorization", bearer(student[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(invoiceId))
                .andExpect(jsonPath("$[0].vietQrUrl").isNotEmpty())
                .andExpect(jsonPath("$[0].payee.bankShortName").value("Vietcombank"))
                .andExpect(jsonPath("$[0].payee.accountNumber").value("0123456789"))
                .andExpect(jsonPath("$[0].payee.accountHolderName").value("NGUYEN VAN A"));
    }

    /** Without a bank account the invoice has no VietQR code and no payee. */
    @Test
    void noBankAccountMeansNoPayee() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        Long[] student = createStudentAccount("Học viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        Long invoiceId = issuedMonthlyInvoice(teacher, student[1], classroom.id());

        mockMvc.perform(get("/api/v1/student/invoices").header("Authorization", bearer(student[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(invoiceId))
                .andExpect(jsonPath("$[0].vietQrUrl").value(nullValue()))
                .andExpect(jsonPath("$[0].payee").value(nullValue()));
    }

    /** A fully paid invoice no longer shows a payee, since there is nothing left to pay. */
    @Test
    void paidInvoiceHasNoPayee() {
        Long teacher = createTeacher("Giáo viên");
        tuitionService.addBankAccount(teacher, new BankAccountRequest("970436", "Vietcombank", "0123456789", "Nguyen Van A", true));
        Long[] student = createStudentAccount("Học viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        Long invoiceId = issuedMonthlyInvoice(teacher, student[1], classroom.id());
        InvoiceResponse paid = invoiceService.recordPayment(teacher, invoiceId, new PaymentRequest(1_000_000L, null,
                TuitionPayment.Method.CASH, null, null));
        assertThat(paid.status()).isEqualTo(TuitionInvoice.Status.PAID);
        assertThat(paid.payee()).isNull();
        assertThat(paid.vietQrUrl()).isNull();
    }

    /** A draft invoice does not expose a payee to the teacher (it is not yet payable). */
    @Test
    void draftInvoiceHasNoPayeeForTeacher() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        tuitionService.addBankAccount(teacher, new BankAccountRequest("970436", "Vietcombank", "0123456789", "Nguyen Van A", true));
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        createManagedStudent(teacher, "An", classroom.id());
        InvoiceResponse draft = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), first, first.plusMonths(1).minusDays(1))).invoices().getFirst();

        mockMvc.perform(get("/api/v1/teacher/invoices/{id}", draft.id()).header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payee").value(nullValue()))
                .andExpect(jsonPath("$.vietQrUrl").value(nullValue()));
    }

    /** The public payment page returns the same payee as the student view. */
    @Test
    void publicPaymentLinkCarriesPayee() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        tuitionService.addBankAccount(teacher, new BankAccountRequest("970436", "Vietcombank", "0123456789", "Nguyen Van A", true));
        Long[] student = createStudentAccount("Học viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        Long invoiceId = issuedMonthlyInvoice(teacher, student[1], classroom.id());
        TuitionInvoice entity = invoiceRepository.findById(invoiceId).orElseThrow();
        entity.setPublicPaymentToken("tok-payee-" + invoiceId);
        invoiceRepository.flush();

        mockMvc.perform(get("/api/v1/public/invoice-payments/{token}", "tok-payee-" + invoiceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payee.bankShortName").value("Vietcombank"))
                .andExpect(jsonPath("$.payee.accountNumber").value("0123456789"))
                .andExpect(jsonPath("$.payee.accountHolderName").value("NGUYEN VAN A"));
    }

    /** Another student or teacher never sees teacher A's payee; the owner still does. */
    @Test
    void payeeIsNotLeakedAcrossTenants() throws Exception {
        Long teacherA = createTeacher("Giáo viên A");
        Long teacherB = createTeacher("Giáo viên B");
        tuitionService.addBankAccount(teacherA, new BankAccountRequest("970436", "Vietcombank", "987654321", "Chu A", true));
        Long[] studentA = createStudentAccount("HV A");
        Long[] studentB = createStudentAccount("HV B");
        ClassDetailResponse classroom = createClass(teacherA, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        Long invoiceId = issuedMonthlyInvoice(teacherA, studentA[1], classroom.id());

        mockMvc.perform(get("/api/v1/student/invoices").header("Authorization", bearer(studentB[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty())
                .andExpect(content().string(not(containsString("987654321"))));
        mockMvc.perform(get("/api/v1/teacher/invoices/{id}", invoiceId).header("Authorization", bearer(teacherB, UserRole.TEACHER)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/invoices/{id}", invoiceId).header("Authorization", bearer(teacherA, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payee.accountNumber").value("987654321"));
    }

    /**
     * With no default flag set, the payee is the oldest active bank account, matching the VietQR code.
     * The short pause keeps the two created_at values apart (they are set in milliseconds, so a tie is possible).
     */
    @Test
    void payeeFallsBackToOldestBankAccount() throws InterruptedException {
        Long teacher = createTeacher("Giáo viên");
        tuitionService.addBankAccount(teacher, new BankAccountRequest("970436", "Vietcombank", "1111111111", "Chu Mot", false));
        Thread.sleep(20);
        tuitionService.addBankAccount(teacher, new BankAccountRequest("970418", "BIDV", "2222222222", "Chu Hai", false));
        bankAccountRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAt(teacher).forEach(a -> a.setDefaultAccount(false));
        bankAccountRepository.flush();
        Long[] student = createStudentAccount("Học viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, first);
        Long invoiceId = issuedMonthlyInvoice(teacher, student[1], classroom.id());

        InvoiceResponse invoice = invoiceService.get(teacher, invoiceId);
        assertThat(invoice.payee()).isNotNull();
        assertThat(invoice.payee().accountNumber()).isEqualTo("1111111111");
        assertThat(invoice.vietQrUrl()).contains("1111111111");
    }

    /** Creates a class without any tuition policy. */
    private ClassDetailResponse classWithoutPolicy(Long teacher, String name) {
        ClassDetailResponse created = createClass(teacher, name, FeeModel.MONTHLY, 1_000_000, start);
        entityManager.flush();
        jdbc.sql("delete from finance.class_tuition_policies where class_id = ?").param(created.id()).update();
        entityManager.clear();
        return created;
    }

    @Autowired
    private jakarta.persistence.EntityManager entityManager;
    @Autowired
    private org.springframework.jdbc.core.simple.JdbcClient jdbc;

    /** Teacher with an ACTIVE monthly class, an ACTIVE per-session class (one charged session) and an ENDED class. */
    private ClassDetailResponse[] threeClasses(Long teacher) {
        ClassDetailResponse monthly = createClass(teacher, "Tháng", FeeModel.MONTHLY, 1_000_000, start);
        createManagedStudent(teacher, "An", monthly.id());
        ClassDetailResponse perSession = createClass(teacher, "Buổi", FeeModel.PER_SESSION, 100_000, start);
        createManagedStudent(teacher, "Bình", perSession.id());
        markPast(teacher, perSession.id(), teacherStudentService.roster(teacher, perSession.id()).getFirst().enrollmentId());
        ClassDetailResponse ended = createClass(teacher, "Đã kết thúc", FeeModel.MONTHLY, 1_000_000, start);
        createManagedStudent(teacher, "Chi", ended.id());
        classroomService.changeStatus(teacher, ended.id(), org.example.be.entity.classroom.ClassStatus.ENDED);
        return new ClassDetailResponse[]{monthly, perSession, ended};
    }

    /** classId null bills every open class and ignores ended ones; a second run creates nothing new. */
    @Test
    void generateForAllOpenClasses() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse[] c = threeClasses(teacher);
        GenerateInvoicesRequest request = new GenerateInvoicesRequest(null, start, LocalDate.now());

        GenerateInvoicesResponse response = invoiceService.generate(teacher, request);
        assertThat(response.created()).isEqualTo(2);
        assertThat(response.classes()).extracting(r -> r.classId()).containsExactlyInAnyOrder(c[0].id(), c[1].id());

        GenerateInvoicesResponse again = invoiceService.generate(teacher, request);
        assertThat(again.created()).isZero();
        assertThat(again.skippedExisting()).isEqualTo(2);
    }

    /** A class without a tuition policy is flagged noPolicy instead of failing the whole run. */
    @Test
    void classWithoutPolicyIsFlaggedInAllClassesRun() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse noPolicy = classWithoutPolicy(teacher, "Chưa có học phí");
        GenerateInvoicesResponse response = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(null, start, LocalDate.now()));
        assertThat(response.created()).isZero();
        assertThat(response.classes()).hasSize(1);
        assertThat(response.classes().getFirst().classId()).isEqualTo(noPolicy.id());
        assertThat(response.classes().getFirst().noPolicy()).isTrue();
    }

    /** Naming a class without a policy explicitly is still a 400. */
    @Test
    void explicitClassWithoutPolicyIsRejected() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse noPolicy = classWithoutPolicy(teacher, "Chưa có học phí");
        assertThatThrownBy(() -> invoiceService.generate(teacher,
                new GenerateInvoicesRequest(noPolicy.id(), start, LocalDate.now())))
                .isInstanceOf(ApiException.class).hasMessageContaining("Lớp chưa thiết lập học phí");
    }

    /** A teacher with no open class cannot generate for all classes. */
    @Test
    void noOpenClassIsRejected() {
        Long teacher = createTeacher("Giáo viên");
        assertThatThrownBy(() -> invoiceService.generate(teacher, new GenerateInvoicesRequest(null, start, LocalDate.now())))
                .isInstanceOf(ApiException.class);
    }

    /** Teacher B generating for all classes only bills B's classes; naming A's class gives 404. */
    @Test
    void generateAllIsTenantIsolated() throws Exception {
        Long teacherA = createTeacher("Giáo viên A");
        Long teacherB = createTeacher("Giáo viên B");
        ClassDetailResponse classA = createClass(teacherA, "Lớp A", FeeModel.MONTHLY, 1_000_000, start);
        createManagedStudent(teacherA, "An", classA.id());
        ClassDetailResponse classB = createClass(teacherB, "Lớp B", FeeModel.MONTHLY, 1_000_000, start);
        createManagedStudent(teacherB, "Bình", classB.id());
        String tokenB = bearer(teacherB, UserRole.TEACHER);

        mockMvc.perform(post("/api/v1/teacher/invoices/generate").header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"periodStart\":\"" + start + "\",\"periodEnd\":\"" + LocalDate.now() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.classes.length()").value(1))
                .andExpect(jsonPath("$.classes[0].classId").value(classB.id()));
        assertThat(invoiceService.generate(teacherA, new GenerateInvoicesRequest(classA.id(), start, LocalDate.now()))
                .created()).isEqualTo(1);

        mockMvc.perform(post("/api/v1/teacher/invoices/generate").header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"classId\":" + classA.id() + ",\"periodStart\":\"" + start + "\",\"periodEnd\":\""
                                + LocalDate.now() + "\"}"))
                .andExpect(status().isNotFound());
    }

    /** The old FE body with a classId still works and returns a single class result. */
    @Test
    void oldBodyWithClassIdStillWorks() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán", FeeModel.MONTHLY, 1_000_000, start);
        createManagedStudent(teacher, "An", classroom.id());
        mockMvc.perform(post("/api/v1/teacher/invoices/generate").header("Authorization", bearer(teacher, UserRole.TEACHER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"classId\":" + classroom.id() + ",\"periodStart\":\"" + start + "\",\"periodEnd\":\""
                                + LocalDate.now() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.classes.length()").value(1))
                .andExpect(jsonPath("$.created").value(1));
    }

    /** Enrolls the student account, generates one monthly invoice for the month and issues it; returns the invoice id. */
    private Long issuedMonthlyInvoice(Long teacher, Long studentId, Long classId) {
        enrollAccount(teacher, studentId, classId, first);
        InvoiceResponse draft = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classId, first, first.plusMonths(1).minusDays(1))).invoices().getFirst();
        return invoiceService.issue(teacher, draft.id()).id();
    }

    /** Monthly class with a 10% / 5-day early discount, one student, invoice issued (1,000,000 VND). */
    private InvoiceResponse issuedEarlyDiscountInvoice(Long teacher) {
        ClassDetailResponse classroom = classroomService.createClass(teacher, new ClassRequest("Anh 6", "Tiếng Anh", "Lớp 6",
                null, null, 20, null, first, null, true, true, true,
                List.of(new WeeklySlotRequest(1, LocalTime.of(18, 0), LocalTime.of(19, 30)),
                        new WeeklySlotRequest(4, LocalTime.of(18, 0), LocalTime.of(19, 30))),
                new TuitionPolicyRequest(FeeModel.MONTHLY, 1_000_000L, null, false, false, 7, null,
                        ClassTuitionPolicy.DiscountType.PERCENTAGE, 10L, 5)));
        createManagedStudent(teacher, "An", classroom.id());
        InvoiceResponse draft = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), first, first.plusMonths(1).minusDays(1))).invoices().getFirst();
        InvoiceResponse issued = invoiceService.issue(teacher, draft.id());
        assertThat(issued.earlyPayableAmount()).isEqualTo(900_000L);
        return issued;
    }

    /** Marks the first past session of the class PRESENT for the enrollment. */
    private void markPast(Long teacher, Long classId, Long enrollmentId) {
        SessionResponse past = sessionService.classSessions(teacher, classId).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).findFirst().orElseThrow();
        sessionService.markAttendance(teacher, past.id(), new MarkAttendanceRequest(
                List.of(new AttendanceItem(enrollmentId, SessionAttendance.Status.PRESENT, null))));
    }

    /** Each payment gets its own increasing, unique "PT" receipt number per teacher and it is returned in the response. */
    @Test
    void receiptNumbersAreSequentialUniqueAndReturned() {
        Long teacher = createTeacher("Giáo viên phiếu thu");
        InvoiceResponse invoice = issuedEarlyDiscountInvoice(teacher);
        invoiceService.recordPayment(teacher, invoice.id(), new PaymentRequest(100_000L, null, TuitionPayment.Method.CASH, null, null));
        InvoiceResponse after = invoiceService.recordPayment(teacher, invoice.id(),
                new PaymentRequest(200_000L, null, TuitionPayment.Method.CASH, null, null));
        List<String> numbers = after.payments().stream().map(p -> p.receiptNumber()).sorted().toList();
        assertThat(numbers).hasSize(2).doesNotContainNull().doesNotHaveDuplicates();
        assertThat(numbers).allMatch(n -> n.startsWith("PT"));
        assertThat(numbers.get(0)).contains(String.valueOf(LocalDate.now(ZONE).getYear()));
        assertThat(numbers.get(1).compareTo(numbers.get(0))).isPositive();
    }

    /** A voided payment keeps its receipt number and still counts in the monthly receipt counter. */
    @Test
    void voidedPaymentKeepsReceiptAndStillCounts() {
        Long teacher = createTeacher("Giáo viên huỷ thu");
        InvoiceResponse invoice = issuedEarlyDiscountInvoice(teacher);
        InvoiceResponse paid = invoiceService.recordPayment(teacher, invoice.id(),
                new PaymentRequest(100_000L, null, TuitionPayment.Method.CASH, null, null));
        Long paymentId = paid.payments().getFirst().id();
        String number = paid.payments().getFirst().receiptNumber();
        invoiceService.voidPayment(teacher, invoice.id(), paymentId, "Nhầm");

        assertThat(number).isNotBlank();
        invoiceRepository.flush();
        assertThat(jdbc.sql("select count(*) from finance.tuition_payments where id = ? and receipt_number = ? and voided_at is not null")
                .params(paymentId, number).query(Long.class).single()).isEqualTo(1L);
        Long counted = jdbc.sql("select receipts_this_month from subscription.teacher_usage_counters_view where teacher_id = ?")
                .param(teacher).query(Long.class).single();
        assertThat(counted).isEqualTo(1L);
    }
}
