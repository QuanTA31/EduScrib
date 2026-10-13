package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.repository.classroom.SessionAttendanceRepository;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.service.audit.AuditLogService;
import org.example.be.config.EduscribProperties;
import org.example.be.util.ExcelKit;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.ClassGenerateResult;
import org.example.be.dto.finance.FinanceDtos.GatewayPaymentResult;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceLineRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceLineResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceSummaryResponse;
import org.example.be.dto.finance.FinanceDtos.PayeeAccountResponse;
import org.example.be.dto.finance.FinanceDtos.PaymentRequest;
import org.example.be.dto.finance.FinanceDtos.PaymentResponse;
import org.example.be.dto.finance.FinanceDtos.PublicInvoiceResponse;
import org.example.be.dto.payment.PayosDtos.PaymentLinkResponse;
import org.example.be.repository.payment.TeacherPayosAccountRepository;
import org.example.be.service.notification.NotificationService;
import org.example.be.util.SecureTokens;
import org.example.be.dto.finance.FinanceDtos.UpdateDraftRequest;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.entity.finance.ClassDiscount;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.entity.finance.EnrollmentSurcharge;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.SessionCountAdjustment;
import org.example.be.entity.finance.TeacherBankAccount;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionInvoiceLine;
import org.example.be.entity.finance.TuitionPayment;
import org.example.be.repository.finance.EnrollmentTuitionOverrideRepository;
import org.example.be.repository.finance.ClassDiscountRepository;
import org.example.be.repository.finance.EnrollmentDiscountRepository;
import org.example.be.repository.finance.EnrollmentSurchargeRepository;
import org.example.be.repository.finance.SessionCountAdjustmentRepository;
import org.example.be.repository.finance.TeacherBankAccountRepository;
import org.example.be.repository.finance.TuitionInvoiceLineRepository;
import org.example.be.repository.finance.TuitionInvoiceRepository;
import org.example.be.repository.finance.TuitionPaymentRepository;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InvoiceService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TuitionInvoiceRepository invoiceRepository;
    private final TuitionInvoiceLineRepository lineRepository;
    private final TuitionPaymentRepository paymentRepository;
    private final EnrollmentTuitionOverrideRepository overrideRepository;
    private final EnrollmentDiscountRepository discountRepository;
    private final ClassDiscountRepository classDiscountRepository;
    private final EnrollmentSurchargeRepository surchargeRepository;
    private final TuitionTermsService termsService;
    private final PrepaidPackageService prepaidPackageService;
    private final SessionCountAdjustmentRepository adjustmentRepository;
    private final TeacherBankAccountRepository bankAccountRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final SessionAttendanceRepository attendanceRepository;
    private final StudentRepository studentRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final ClassroomAccess access;
    private final TuitionNotifier tuitionNotifier;
    private final AuditLogService auditLogService;
    private final JdbcClient jdbc;
    private final EduscribProperties properties;
    private final TeacherPayosAccountRepository payosAccountRepository;
    private final NotificationService notificationService;

    // ----- queries -----

    /** Teacher's invoices filtered by class and status, optionally only overdue ones (without lines/payments). */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> search(Long teacherId, Long classId, TuitionInvoice.Status status, Boolean overdueOnly) {
        return search(teacherId, classId, status, overdueOnly, null);
    }

    /** Same as {@link #search(Long, Long, TuitionInvoice.Status, Boolean)}, limited to periods overlapping the month of {@code month}. */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> search(Long teacherId, Long classId, TuitionInvoice.Status status, Boolean overdueOnly,
                                        LocalDate month) {
        List<TuitionInvoice> found;
        if (month != null) {
            LocalDate first = month.withDayOfMonth(1);
            found = invoiceRepository.searchOverlapping(teacherId, classId, status, first, first.plusMonths(1).minusDays(1));
        } else {
            found = invoiceRepository.search(teacherId, classId, status);
        }
        List<InvoiceResponse> invoices = toResponses(found, false);
        return Boolean.TRUE.equals(overdueOnly) ? invoices.stream().filter(InvoiceResponse::overdue).toList() : invoices;
    }

    /**
     * Totals of a collection month (invoices whose period overlaps it), optionally for one class: billed and received
     * amounts of issued invoices, unpaid and overdue amounts/counts, paid and draft counts, and the collected percentage.
     */
    @Transactional(readOnly = true)
    public InvoiceSummaryResponse summary(Long teacherId, Long classId, LocalDate month) {
        if (classId != null) {
            access.requireClass(teacherId, classId);
        }
        LocalDate first = month.withDayOfMonth(1);
        List<InvoiceResponse> all = search(teacherId, classId, null, null, first).stream()
                .filter(i -> i.status() != TuitionInvoice.Status.VOID).toList();
        List<InvoiceResponse> issued = all.stream().filter(i -> i.status() != TuitionInvoice.Status.DRAFT).toList();
        List<InvoiceResponse> unpaid = issued.stream().filter(i -> i.remainingAmount() > 0).toList();
        List<InvoiceResponse> overdue = unpaid.stream().filter(InvoiceResponse::overdue).toList();
        long billed = issued.stream().mapToLong(InvoiceResponse::totalAmount).sum();
        long received = issued.stream().mapToLong(InvoiceResponse::paidAmount).sum();
        return new InvoiceSummaryResponse(first, issued.size(), billed, received,
                unpaid.stream().mapToLong(InvoiceResponse::remainingAmount).sum(), unpaid.size(),
                overdue.stream().mapToLong(InvoiceResponse::remainingAmount).sum(), overdue.size(),
                (int) issued.stream().filter(i -> i.status() == TuitionInvoice.Status.PAID).count(),
                all.size() - issued.size(), billed == 0 ? 0 : (int) Math.round(received * 100.0 / billed));
    }

    /** One invoice of the teacher with lines, payments and VietQR link. */
    @Transactional(readOnly = true)
    public InvoiceResponse get(Long teacherId, Long invoiceId) {
        return toResponses(List.of(requireInvoice(teacherId, invoiceId)), true).getFirst();
    }

    /** One issued invoice of the student (404 for drafts and other students' invoices). */
    @Transactional(readOnly = true)
    public InvoiceResponse forStudent(Long studentId, Long invoiceId) {
        TuitionInvoice invoice = invoiceRepository.findById(invoiceId)
                .filter(i -> i.getStudentId().equals(studentId) && i.getInvoiceStatus() != TuitionInvoice.Status.DRAFT
                        && i.getInvoiceStatus() != TuitionInvoice.Status.VOID)
                .orElseThrow(() -> ApiException.notFound("phiếu học phí"));
        return toResponses(List.of(invoice), true).getFirst();
    }

    /** Excel list of the teacher's invoices with the same filters as the screen. */
    @Transactional(readOnly = true)
    public byte[] exportExcel(Long teacherId, Long classId, TuitionInvoice.Status status) {
        List<InvoiceResponse> rows = search(teacherId, classId, status, null).stream()
                .filter(i -> status != null || i.status() != TuitionInvoice.Status.VOID).toList();
        Map<TuitionInvoice.Status, String> labels = Map.of(TuitionInvoice.Status.DRAFT, "Nháp",
                TuitionInvoice.Status.ISSUED, "Chưa đóng", TuitionInvoice.Status.PARTIALLY_PAID, "Đóng một phần",
                TuitionInvoice.Status.PAID, "Đã đóng", TuitionInvoice.Status.VOID, "Đã huỷ");
        return ExcelKit.table("Học phí", List.<ExcelKit.Column<InvoiceResponse>>of(
                new ExcelKit.Column<>("Số phiếu", 16, InvoiceResponse::invoiceNumber),
                new ExcelKit.Column<>("Học viên", 24, InvoiceResponse::studentName),
                new ExcelKit.Column<>("Lớp", 26, InvoiceResponse::className),
                new ExcelKit.Column<>("Từ ngày", 12, InvoiceResponse::periodStart),
                new ExcelKit.Column<>("Đến ngày", 12, InvoiceResponse::periodEnd),
                new ExcelKit.Column<>("Hạn đóng", 12, InvoiceResponse::dueDate),
                new ExcelKit.Column<>("Tổng cộng", 14, InvoiceResponse::subtotalAmount),
                new ExcelKit.Column<>("Giảm trừ", 12, InvoiceResponse::discountAmount),
                new ExcelKit.Column<>("Phải đóng", 14, InvoiceResponse::totalAmount),
                new ExcelKit.Column<>("Đã đóng", 14, InvoiceResponse::paidAmount),
                new ExcelKit.Column<>("Còn lại", 14, InvoiceResponse::remainingAmount),
                new ExcelKit.Column<>("Trạng thái", 16, i -> i.overdue() ? "Quá hạn" : labels.get(i.status()))), rows);
    }

    /** Invoices a student (or the parent on the same account) can see: issued ones, across all teachers. */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> forStudent(Long studentId) {
        return toResponses(invoiceRepository.findByStudentIdAndInvoiceStatusInOrderByBillingPeriodStartDesc(studentId,
                List.of(TuitionInvoice.Status.ISSUED, TuitionInvoice.Status.PARTIALLY_PAID, TuitionInvoice.Status.PAID)), true);
    }

    // ----- generation -----

    /**
     * Creates DRAFT invoices for the period, either for one class ({@code classId} set; 404 when not the caller's,
     * 400 when it has no tuition policy) or for every open (ACTIVE/PAUSED) class of the teacher ({@code classId}
     * null; classes without a policy at the period start are skipped and flagged {@code noPolicy}; 400 when the
     * teacher has no open class). Ended/cancelled classes are only billed when chosen explicitly. Per class,
     * enrollments outside the period are ignored (not counted); the others are skipped, and counted per reason, when
     * the student is paused, already has an invoice for the same period (monthly/per-session: any overlapping
     * period), still has package sessions left (prepaid classes) or has nothing to bill (per-session classes: no
     * charged session and no unbilled adjustment). Totals add up all classes; {@code skipped} is the sum of reasons.
     */
    @Transactional
    public GenerateInvoicesResponse generate(Long teacherId, GenerateInvoicesRequest request) {
        if (request.periodEnd().isBefore(request.periodStart())) {
            throw ApiException.badRequest("Kỳ học phí không hợp lệ");
        }
        LocalDate start = request.periodStart();
        LocalDate end = request.periodEnd();
        List<TuitionInvoice> created = new ArrayList<>();
        List<ClassGenerateResult> classes = new ArrayList<>();
        GenerateTally total = new GenerateTally();
        if (request.classId() != null) {
            Classroom classroom = access.requireClass(teacherId, request.classId());
            ClassTuitionPolicy policy = termsService.policyAt(classroom.getId(), start)
                    .orElseThrow(() -> ApiException.badRequest("Lớp chưa thiết lập học phí"));
            classes.add(generateForClass(classroom, policy, start, end, created, total));
        } else {
            List<Classroom> open = classroomRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId)
                    .stream()
                    .filter(c -> c.getClassStatus() == ClassStatus.ACTIVE || c.getClassStatus() == ClassStatus.PAUSED)
                    .toList();
            if (open.isEmpty()) {
                throw ApiException.badRequest("Bạn chưa có lớp đang mở");
            }
            for (Classroom classroom : open) {
                Optional<ClassTuitionPolicy> policy = termsService.policyAt(classroom.getId(), start);
                if (policy.isEmpty()) {
                    classes.add(new ClassGenerateResult(classroom.getId(), classroom.getClassName(), 0, 0, true));
                    continue;
                }
                classes.add(generateForClass(classroom, policy.get(), start, end, created, total));
            }
        }
        return new GenerateInvoicesResponse(created.size(), total.skipped(), toResponses(created, false),
                total.existing, total.paused, total.noCharge, total.packageBalance, classes);
    }

    /** Skip counters of one generation run, by reason (shared by every class of the run). */
    private static final class GenerateTally {
        private int existing;
        private int paused;
        private int noCharge;
        private int packageBalance;

        /** Sum of every skip reason. */
        int skipped() {
            return existing + paused + noCharge + packageBalance;
        }
    }

    /**
     * Generates drafts for the enrollments of one class (see {@link #generate}), appending them to {@code created}
     * and adding skips to {@code total}; returns the per-class result.
     */
    private ClassGenerateResult generateForClass(Classroom classroom, ClassTuitionPolicy policy, LocalDate start,
                                                 LocalDate end, List<TuitionInvoice> created, GenerateTally total) {
        boolean prepaid = policy.getFeeModel() == FeeModel.PREPAID_PACKAGE;
        int createdBefore = created.size();
        int skippedBefore = total.skipped();
        for (ClassEnrollment enrollment : enrollmentRepository.findByClassIdAndDeletedAtIsNull(classroom.getId())) {
            boolean activeInPeriod = !enrollment.getEnrolledOn().isAfter(end)
                    && (enrollment.getLeftOn() == null || !enrollment.getLeftOn().isBefore(start));
            if (!activeInPeriod) {
                continue;
            }
            if (enrollment.getEnrollmentStatus() == ClassEnrollment.Status.PAUSED) {
                total.paused++;
                continue;
            }
            boolean billed = prepaid
                    ? invoiceRepository.existsForPeriod(enrollment.getId(), start, end)
                    : invoiceRepository.existsOverlapping(enrollment.getId(), start, end);
            if (billed) {
                total.existing++;
                continue;
            }
            if (prepaid && !needsNewPackage(enrollment)) {
                total.packageBalance++;
                continue;
            }
            if (policy.getFeeModel() == FeeModel.PER_SESSION && nothingToBill(classroom, enrollment, policy, start, end)) {
                total.noCharge++;
                continue;
            }
            created.add(createDraft(classroom, enrollment, policy, start, end));
        }
        return new ClassGenerateResult(classroom.getId(), classroom.getClassName(), created.size() - createdBefore,
                total.skipped() - skippedBefore, false);
    }

    /** Per-session student with no charged session in the period and no unbilled session adjustment up to its end. */
    private boolean nothingToBill(Classroom classroom, ClassEnrollment enrollment, ClassTuitionPolicy policy,
                                  LocalDate periodStart, LocalDate periodEnd) {
        TuitionTerms terms = TuitionTerms.of(policy, overrideRepository.findByEnrollmentId(enrollment.getId()).orElse(null));
        return chargedSessionCount(classroom, enrollment, terms, periodStart, periodEnd) == 0
                && adjustmentRepository.findByEnrollmentIdAndAppliedToInvoiceIdIsNullAndDeletedAtIsNullAndEffectiveDateLessThanEqual(
                        enrollment.getId(), periodEnd).isEmpty();
    }

    /** Attended sessions of the enrollment in the period (class time zone, inclusive dates) that the terms charge for. */
    private long chargedSessionCount(Classroom classroom, ClassEnrollment enrollment, TuitionTerms terms,
                                     LocalDate periodStart, LocalDate periodEnd) {
        ZoneId zone = ZoneId.of(classroom.getTimezone());
        return attendanceRepository.findForEnrollmentInRange(enrollment.getId(),
                        periodStart.atStartOfDay(zone).toInstant(), periodEnd.plusDays(1).atStartOfDay(zone).toInstant())
                .stream().filter(a -> terms.isCharged(a.getAttendanceStatus())).count();
    }

    /** Prepaid students get a new package invoice only when their balance is used up. */
    private boolean needsNewPackage(ClassEnrollment enrollment) {
        return prepaidPackageService.balance(enrollment).map(b -> b.remainingSessions() <= 0).orElse(true);
    }

    /** Draft invoice for one more session package of a prepaid student (any time, e.g. before the balance runs out). */
    @Transactional
    public InvoiceResponse createPackageInvoice(Long teacherId, Long enrollmentId) {
        ClassEnrollment enrollment = access.requireEnrollment(teacherId, enrollmentId);
        Classroom classroom = access.requireClass(teacherId, enrollment.getClassId());
        LocalDate today = LocalDate.now(properties.zoneId());
        ClassTuitionPolicy policy = termsService.policyAt(classroom.getId(), today)
                .filter(p -> p.getFeeModel() == FeeModel.PREPAID_PACKAGE)
                .orElseThrow(() -> ApiException.badRequest("Lớp không tính học phí theo gói"));
        if (invoiceRepository.existsForPeriod(enrollmentId, today, today)) {
            throw ApiException.badRequest("Hôm nay đã lập phiếu gói cho học viên này");
        }
        return get(teacherId, createDraft(classroom, enrollment, policy, today, today).getId());
    }

    /** Creates a draft invoice for the enrollment and period, computing its lines from the effective tuition terms. */
    public TuitionInvoice createDraft(Classroom classroom, ClassEnrollment enrollment, ClassTuitionPolicy policy,
                                      LocalDate periodStart, LocalDate periodEnd) {
        TuitionInvoice invoice = new TuitionInvoice();
        invoice.setTeacherId(classroom.getTeacherId());
        invoice.setEnrollmentId(enrollment.getId());
        invoice.setClassId(classroom.getId());
        invoice.setStudentId(enrollment.getStudentId());
        invoice.setInvoiceNumber(nextNumber(classroom.getTeacherId(), "INVOICE", "HP", periodStart.getYear()));
        invoice.setFeeModel(policy.getFeeModel());
        invoice.setBillingPeriodStart(periodStart);
        invoice.setBillingPeriodEnd(periodEnd);
        invoiceRepository.save(invoice);

        TuitionTerms terms = TuitionTerms.of(policy, overrideRepository.findByEnrollmentId(enrollment.getId()).orElse(null));
        List<TuitionInvoiceLine> lines = computeLines(classroom, enrollment, terms, periodStart, periodEnd, invoice.getId());
        saveLinesAndTotals(invoice, lines);
        return invoice;
    }

    /**
     * Computes invoice lines: base fee by fee model (per-session counts charged attendance), unbilled session
     * adjustments (not for prepaid), surcharges, then per-student and class-wide discounts overlapping the period
     * (percentages are taken of the amount after surcharges).
     */
    private List<TuitionInvoiceLine> computeLines(Classroom classroom, ClassEnrollment enrollment, TuitionTerms terms,
                                                  LocalDate periodStart, LocalDate periodEnd, Long invoiceId) {
        List<TuitionInvoiceLine> lines = new ArrayList<>();
        long fee = terms.feeAmount();
        String period = DAY.format(periodStart) + " – " + DAY.format(periodEnd);
        switch (terms.feeModel()) {
            case MONTHLY -> lines.add(line(TuitionInvoiceLine.Type.MONTHLY_FEE, "Học phí tháng (" + period + ")", 1, fee));
            case PREPAID_PACKAGE -> lines.add(line(TuitionInvoiceLine.Type.PACKAGE_FEE,
                    "Gói " + terms.policy().getPackageSessionCount() + " buổi", 1, fee));
            case PER_SESSION -> {
                long charged = chargedSessionCount(classroom, enrollment, terms, periodStart, periodEnd);
                lines.add(line(TuitionInvoiceLine.Type.SESSION_FEE, "Số buổi học (" + period + ")", (int) charged, fee));
            }
        }
        // Manual +/- sessions: billed for per-session and monthly classes; prepaid classes change the package balance.
        if (terms.feeModel() != FeeModel.PREPAID_PACKAGE) {
            for (SessionCountAdjustment adjustment : adjustmentRepository
                    .findByEnrollmentIdAndAppliedToInvoiceIdIsNullAndDeletedAtIsNullAndEffectiveDateLessThanEqual(enrollment.getId(), periodEnd)) {
                long unit = adjustment.getUnitAmount() != null ? adjustment.getUnitAmount()
                        : terms.feeModel() == FeeModel.PER_SESSION ? fee : 0;
                String label = (adjustment.getAdjustmentCount() > 0 ? "Thêm buổi: " : "Bớt buổi: ") + adjustment.getReason();
                TuitionInvoiceLine adjustmentLine = line(TuitionInvoiceLine.Type.SESSION_ADJUSTMENT, label,
                        adjustment.getAdjustmentCount(), unit);
                adjustmentLine.setRelatedAdjustmentId(adjustment.getId());
                lines.add(adjustmentLine);
                adjustment.setAppliedToInvoiceId(invoiceId);
            }
        }
        long base = Math.max(0, lines.stream().mapToLong(TuitionInvoiceLine::getLineAmount).sum());
        for (EnrollmentSurcharge surcharge : surchargeRepository.findByEnrollmentIdAndDeletedAtIsNullOrderByValidFromDesc(enrollment.getId())) {
            if (!surcharge.overlaps(periodStart, periodEnd)) {
                continue;
            }
            long amount = switch (surcharge.getSurchargeType()) {
                case PERCENTAGE -> Math.round(base * surcharge.getSurchargeValue() / 100.0);
                case FIXED_AMOUNT -> surcharge.getSurchargeValue();
            };
            if (amount > 0) {
                String label = surcharge.getSurchargeType() == EnrollmentSurcharge.Type.PERCENTAGE
                        ? "Tăng " + surcharge.getSurchargeValue() + "%" : "Phụ thu";
                TuitionInvoiceLine surchargeLine = line(TuitionInvoiceLine.Type.SURCHARGE,
                        label + (surcharge.getReason() != null ? ": " + surcharge.getReason() : ""), 1, amount);
                surchargeLine.setRelatedSurchargeId(surcharge.getId());
                lines.add(surchargeLine);
            }
        }
        long subtotal = Math.max(0, lines.stream().mapToLong(TuitionInvoiceLine::getLineAmount).sum());
        for (EnrollmentDiscount discount : discountRepository.findByEnrollmentIdAndDeletedAtIsNullOrderByValidFromDesc(enrollment.getId())) {
            if (discount.overlaps(periodStart, periodEnd)) {
                TuitionInvoiceLine discountLine = discountLine(discount.getDiscountType(), discount.getDiscountValue(),
                        discount.getReason(), "", subtotal, terms, fee);
                if (discountLine != null) {
                    discountLine.setRelatedDiscountId(discount.getId());
                    lines.add(discountLine);
                }
            }
        }
        for (ClassDiscount discount : classDiscountRepository.findByClassIdAndDeletedAtIsNullOrderByValidFromDesc(classroom.getId())) {
            if (discount.overlaps(periodStart, periodEnd)) {
                TuitionInvoiceLine discountLine = discountLine(discount.getDiscountType(), discount.getDiscountValue(),
                        discount.getReason(), " (cả lớp)", subtotal, terms, fee);
                if (discountLine != null) {
                    discountLine.setRelatedClassDiscountId(discount.getId());
                    lines.add(discountLine);
                }
            }
        }
        return lines;
    }

    /**
     * Negative DISCOUNT line for a discount rule, or null when it is worth nothing (e.g. free sessions on a monthly
     * class). Percentages apply to {@code subtotal}; free sessions are worth the per-session fee.
     */
    private TuitionInvoiceLine discountLine(EnrollmentDiscount.Type type, long value, String reason, String scope,
                                            long subtotal, TuitionTerms terms, long fee) {
        long amount = switch (type) {
            case PERCENTAGE -> Math.round(subtotal * value / 100.0);
            case FIXED_AMOUNT -> value;
            case FREE_SESSIONS -> terms.feeModel() == FeeModel.PER_SESSION ? value * fee : 0;
        };
        if (amount <= 0) {
            return null;
        }
        String label = switch (type) {
            case PERCENTAGE -> "Giảm " + value + "%";
            case FIXED_AMOUNT -> "Giảm trừ";
            case FREE_SESSIONS -> "Miễn phí " + value + " buổi";
        };
        return line(TuitionInvoiceLine.Type.DISCOUNT, label + scope + (reason != null ? ": " + reason : ""), 1, -amount);
    }

    // ----- draft editing & lifecycle -----

    /**
     * Replaces the lines and note of a draft invoice and recomputes totals. A line sent with the {@code id} of one of
     * this invoice's lines keeps its links (adjustment, discounts, surcharge); any other id, or the same id twice, is
     * rejected (400). Session adjustments billed on this invoice whose line was removed are released so a later
     * invoice bills them (and they can be deleted).
     */
    @Transactional
    public InvoiceResponse updateDraft(Long teacherId, Long invoiceId, UpdateDraftRequest request) {
        TuitionInvoice invoice = requireInvoice(teacherId, invoiceId);
        requireStatus(invoice, TuitionInvoice.Status.DRAFT, "Chỉ sửa được phiếu nháp");
        Map<Long, TuitionInvoiceLine> previous = lineRepository.findByInvoiceIdOrderByDisplayOrder(invoiceId).stream()
                .collect(Collectors.toMap(TuitionInvoiceLine::getId, Function.identity()));
        Set<Long> usedIds = new HashSet<>();
        List<TuitionInvoiceLine> lines = new ArrayList<>();
        for (InvoiceLineRequest lineRequest : request.lines()) {
            TuitionInvoiceLine line = line(lineRequest);
            if (lineRequest.id() != null) {
                TuitionInvoiceLine old = previous.get(lineRequest.id());
                if (old == null || !usedIds.add(lineRequest.id())) {
                    throw ApiException.badRequest("Dòng phiếu không hợp lệ");
                }
                line.setRelatedAdjustmentId(old.getRelatedAdjustmentId());
                line.setRelatedDiscountId(old.getRelatedDiscountId());
                line.setRelatedClassDiscountId(old.getRelatedClassDiscountId());
                line.setRelatedSurchargeId(old.getRelatedSurchargeId());
            }
            lines.add(line);
        }
        lineRepository.deleteByInvoiceId(invoiceId);
        saveLinesAndTotals(invoice, lines);
        invoice.setNote(request.note());
        Set<Long> keptAdjustments = lines.stream().map(TuitionInvoiceLine::getRelatedAdjustmentId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        adjustmentRepository.findByAppliedToInvoiceIdAndDeletedAtIsNull(invoiceId).stream()
                .filter(a -> !keptAdjustments.contains(a.getId()))
                .forEach(a -> a.setAppliedToInvoiceId(null));
        return get(teacherId, invoiceId);
    }

    /**
     * Issues a draft: sets due date from the policy, marks zero-total invoices PAID, creates the prepaid package for
     * package invoices and notifies the student.
     */
    @Transactional
    public InvoiceResponse issue(Long teacherId, Long invoiceId) {
        TuitionInvoice invoice = requireInvoice(teacherId, invoiceId);
        requireStatus(invoice, TuitionInvoice.Status.DRAFT, "Phiếu đã được phát hành");
        ClassTuitionPolicy policy = termsService.policyAt(invoice.getClassId(), invoice.getBillingPeriodStart()).orElseThrow();
        LocalDate today = LocalDate.now(properties.zoneId());
        invoice.setInvoiceStatus(invoice.getTotalAmount() == 0 ? TuitionInvoice.Status.PAID : TuitionInvoice.Status.ISSUED);
        invoice.setIssuedAt(Instant.now());
        invoice.setDueDate(today.plusDays(policy.getPaymentDueDays()));
        offerEarlyDiscount(invoice, policy, today);
        if (invoice.getFeeModel() == FeeModel.PREPAID_PACKAGE && policy.getPackageSessionCount() != null) {
            int packages = lineRepository.findByInvoiceIdOrderByDisplayOrder(invoiceId).stream()
                    .filter(l -> l.getLineType() == TuitionInvoiceLine.Type.PACKAGE_FEE)
                    .mapToInt(TuitionInvoiceLine::getQuantity).sum();
            if (packages > 0) {
                invoiceRepository.flush();
                prepaidPackageService.createForInvoice(invoice, packages * policy.getPackageSessionCount(), properties.zoneId());
            }
        }
        if (invoice.getTotalAmount() > 0) {
            tuitionNotifier.send(invoice, "INVOICE_ISSUED", "Phiếu học phí " + invoice.getInvoiceNumber(),
                    "Số tiền " + money(invoice.getTotalAmount()) + ", hạn đóng " + DAY.format(invoice.getDueDate()) + ".");
        }
        return get(teacherId, invoiceId);
    }

    /** Issues every draft of the teacher (optionally one class); returns how many were issued. */
    @Transactional
    public int issueAllDrafts(Long teacherId, Long classId) {
        List<TuitionInvoice> drafts = invoiceRepository.search(teacherId, classId, TuitionInvoice.Status.DRAFT);
        drafts.forEach(d -> issue(teacherId, d.getId()));
        return drafts.size();
    }

    /** Deletes a draft invoice and releases its session adjustments. */
    @Transactional
    public void deleteDraft(Long teacherId, Long invoiceId) {
        TuitionInvoice invoice = requireInvoice(teacherId, invoiceId);
        requireStatus(invoice, TuitionInvoice.Status.DRAFT, "Chỉ xoá được phiếu nháp; phiếu đã phát hành hãy huỷ");
        adjustmentRepository.releaseFromInvoice(invoiceId);
        lineRepository.deleteByInvoiceId(invoiceId);
        invoiceRepository.delete(invoice);
    }

    /** Voids an invoice without active payments, releasing adjustments and cancelling its prepaid package (audited). */
    @Transactional
    public InvoiceResponse voidInvoice(Long teacherId, Long invoiceId, String reason) {
        TuitionInvoice invoice = requireLockedInvoice(teacherId, invoiceId);
        if (invoice.getInvoiceStatus() == TuitionInvoice.Status.VOID) {
            throw ApiException.badRequest("Phiếu đã huỷ");
        }
        if (!paymentRepository.findByInvoiceIdAndVoidedAtIsNullOrderByPaidAt(invoiceId).isEmpty()) {
            throw ApiException.badRequest("Phiếu đã có thanh toán, hãy huỷ các khoản thanh toán trước");
        }
        adjustmentRepository.releaseFromInvoice(invoiceId);
        prepaidPackageService.cancelForInvoice(invoiceId);
        auditLogService.record(teacherId, teacherId, "INVOICE_VOIDED", "tuition_invoices", invoiceId,
                Map.of("status", invoice.getInvoiceStatus().name()), Map.of("status", "VOID", "reason", Objects.toString(reason, "")));
        invoice.setInvoiceStatus(TuitionInvoice.Status.VOID);
        invoice.setVoidedAt(Instant.now());
        invoice.setVoidReason(reason);
        return get(teacherId, invoiceId);
    }

    /**
     * Records a payment entered by the teacher up to the remaining amount, issues a numbered receipt and updates the
     * invoice status. PAYOS payments are recorded only by the system (400); a payment date in the future (beyond a
     * 5-minute clock tolerance) is rejected (400); no date means now.
     */
    @Transactional
    public InvoiceResponse recordPayment(Long teacherId, Long invoiceId, PaymentRequest request) {
        if (request.paymentMethod() == TuitionPayment.Method.PAYOS) {
            throw ApiException.badRequest("Thanh toán PayOS được ghi nhận tự động");
        }
        if (request.paidAt() != null && request.paidAt().isAfter(Instant.now().plus(Duration.ofMinutes(5)))) {
            throw ApiException.badRequest("Ngày thu không được ở tương lai");
        }
        TuitionInvoice invoice = requireLockedInvoice(teacherId, invoiceId);
        if (!isOpen(invoice)) {
            throw ApiException.badRequest("Chỉ ghi nhận thanh toán cho phiếu đã phát hành và chưa đóng đủ");
        }
        long paid = paidAmount(invoiceId);
        if (request.amount() > invoice.getTotalAmount() - paid) {
            throw ApiException.badRequest("Số tiền vượt quá số còn phải thu (" + money(invoice.getTotalAmount() - paid) + ")");
        }
        savePaymentWithReceipt(invoice, request.amount(), request.paidAt() != null ? request.paidAt() : Instant.now(),
                request.paymentMethod(), request.transactionReference(), request.note());
        return get(teacherId, invoiceId);
    }

    /**
     * Records money received through the teacher's PayOS account (webhook or reconciliation) on a row-locked invoice:
     * same receipt / early-discount / status rules as a manual payment, then notifies the teacher and the student and
     * audits it (system actor). Never throws for business reasons: an invoice that is no longer open or an amount
     * above what is left is returned as rejected so the caller can flag it for review (an exception here would mark
     * the webhook transaction rollback-only).
     */
    @Transactional
    public GatewayPaymentResult recordGatewayPayment(Long teacherId, Long invoiceId, long amount, Instant paidAt,
                                                     String reference, String note) {
        TuitionInvoice invoice = invoiceRepository.findWithLockByIdAndTeacherId(invoiceId, teacherId).orElse(null);
        if (invoice == null) {
            return new GatewayPaymentResult(null, null, "phiếu không còn tồn tại");
        }
        if (!isOpen(invoice)) {
            return new GatewayPaymentResult(null, null, invoice.getInvoiceStatus() == TuitionInvoice.Status.VOID
                    ? "phiếu đã bị huỷ" : "phiếu đã được đóng đủ");
        }
        long remaining = invoice.getTotalAmount() - paidAmount(invoiceId);
        if (amount > remaining) {
            return new GatewayPaymentResult(null, null, "số tiền vượt số còn phải thu (" + money(remaining) + ")");
        }
        TuitionPayment saved = savePaymentWithReceipt(invoice, amount, paidAt, TuitionPayment.Method.PAYOS, reference, note);
        paymentRepository.flush();
        long left = Math.max(0, invoice.getTotalAmount() - paidAmount(invoiceId));
        String studentName = studentRepository.findById(invoice.getStudentId()).map(Student::getDisplayName).orElse("");
        notificationService.notify(teacherId, "PAYOS_PAYMENT_RECEIVED", "Đã nhận " + money(amount) + " qua PayOS",
                "Phiếu " + invoice.getInvoiceNumber() + " · " + studentName + " — đã tự ghi nhận, phiếu thu "
                        + saved.getReceiptNumber(), "/app/tuition");
        tuitionNotifier.send(invoice, "PAYMENT_RECEIVED", "Đã nhận thanh toán phiếu " + invoice.getInvoiceNumber(),
                "Số tiền " + money(amount) + " qua PayOS. Còn lại " + money(left) + ".");
        auditLogService.record(null, teacherId, "PAYOS_PAYMENT_RECORDED", "tuition_payments", saved.getId(),
                null, Map.of("invoiceNumber", invoice.getInvoiceNumber(), "amount", amount,
                        "reference", Objects.toString(reference, ""), "receiptNumber", saved.getReceiptNumber()));
        return new GatewayPaymentResult(saved.getId(), saved.getReceiptNumber(), null);
    }

    /**
     * Saves a payment carrying its numbered receipt ("PT…", per teacher and year), applies the early-payment discount
     * and refreshes the invoice status (shared by manual and PayOS payments). The invoice must be open and the amount
     * within the remaining amount.
     */
    private TuitionPayment savePaymentWithReceipt(TuitionInvoice invoice, long amount, Instant paidAt,
                                                TuitionPayment.Method method, String reference, String note) {
        TuitionPayment payment = new TuitionPayment();
        payment.setTeacherId(invoice.getTeacherId());
        payment.setInvoiceId(invoice.getId());
        payment.setAmount(amount);
        payment.setPaidAt(paidAt);
        payment.setPaymentMethod(method);
        payment.setTransactionReference(reference);
        payment.setNote(note);
        payment.setRecordedByUserId(invoice.getTeacherId());
        payment.setReceiptNumber(nextNumber(invoice.getTeacherId(), "RECEIPT", "PT", paidAt.atZone(properties.zoneId()).getYear()));
        payment.setReceiptIssuedAt(Instant.now());
        paymentRepository.save(payment);

        applyEarlyDiscount(invoice, payment);
        refreshPaymentStatus(invoice);
        return payment;
    }

    // ----- PayOS: public payment link -----

    /**
     * Public payment page URL of an open invoice ({app-url}/pay/{token}); the token is created on first use and then
     * reused. 404 when the invoice belongs to another teacher; 400 when nothing is left to pay or PayOS is not active.
     */
    @Transactional
    public PaymentLinkResponse paymentLink(Long teacherId, Long invoiceId) {
        TuitionInvoice invoice = requireInvoice(teacherId, invoiceId);
        if (!isOpen(invoice) || invoice.getTotalAmount() - paidAmount(invoiceId) <= 0) {
            throw ApiException.badRequest("Phiếu không còn khoản cần thanh toán");
        }
        if (payosAccountRepository.findEnabledTeacherIds(List.of(teacherId)).isEmpty()) {
            throw ApiException.badRequest("Kết nối PayOS ở Cài đặt để tạo link thanh toán online");
        }
        if (invoice.getPublicPaymentToken() == null) {
            invoice.setPublicPaymentToken(SecureTokens.randomUrlToken());
        }
        return new PaymentLinkResponse(appUrl() + "/pay/" + invoice.getPublicPaymentToken());
    }

    /** Invoice of a public payment page; 404 for an unknown token or a draft / void invoice. */
    @Transactional(readOnly = true)
    public PublicInvoiceResponse forPaymentToken(String token) {
        InvoiceResponse r = toResponses(List.of(invoiceForPaymentToken(token)), true).getFirst();
        return new PublicInvoiceResponse(r.invoiceNumber(), r.teacherName(), r.className(), r.studentName(),
                r.periodStart(), r.periodEnd(), r.status(), r.overdue(), r.subtotalAmount(), r.discountAmount(),
                r.totalAmount(), r.paidAmount(), r.remainingAmount(), r.dueDate(), r.note(), r.vietQrUrl(), r.lines(),
                r.earlyDiscountAmount(), r.earlyDiscountUntil(), r.earlyPayableAmount(), r.payosEnabled(),
                r.payee());
    }

    /** Issued (non-draft, non-void) invoice of a public payment token; 404 otherwise. */
    @Transactional(readOnly = true)
    public TuitionInvoice invoiceForPaymentToken(String token) {
        Optional<TuitionInvoice> found = token == null || token.isBlank() ? Optional.empty()
                : invoiceRepository.findByPublicPaymentToken(token);
        return found.filter(i -> i.getInvoiceStatus() != TuitionInvoice.Status.DRAFT
                        && i.getInvoiceStatus() != TuitionInvoice.Status.VOID)
                .orElseThrow(() -> ApiException.notFound("link thanh toán"));
    }

    /**
     * Amount an online payment should take today: the early-payment amount when the offer applies (the rest is then
     * written off automatically), otherwise the remaining amount (same rule as the VietQR code).
     */
    public static long checkoutAmount(InvoiceResponse invoice) {
        Long early = invoice.earlyPayableAmount();
        return early != null && early > 0 ? early : invoice.remainingAmount();
    }

    /**
     * Freezes the class's early-payment discount on an invoice being issued: a percentage of the total or a fixed
     * amount (never more than the total), valid until {@code earlyDiscountDays} after today.
     */
    private static void offerEarlyDiscount(TuitionInvoice invoice, ClassTuitionPolicy policy, LocalDate today) {
        if (policy.getEarlyDiscountType() == null || invoice.getTotalAmount() == 0) {
            return;
        }
        long amount = policy.getEarlyDiscountType() == ClassTuitionPolicy.DiscountType.PERCENTAGE
                ? Math.round(invoice.getTotalAmount() * policy.getEarlyDiscountValue() / 100.0)
                : Math.min(policy.getEarlyDiscountValue(), invoice.getTotalAmount());
        if (amount > 0) {
            invoice.setEarlyDiscountAmount(amount);
            invoice.setEarlyDiscountUntil(today.plusDays(policy.getEarlyDiscountDays()));
        }
    }

    /**
     * When a payment made by the early-payment date leaves no more than the offered discount unpaid, the rest is
     * written off as a DISCOUNT line ("Ưu đãi đóng sớm") linked to that payment, so the invoice becomes paid. Applied
     * at most once per invoice (while the line exists); the offer date is kept so voiding payments can restore it.
     */
    private void applyEarlyDiscount(TuitionInvoice invoice, TuitionPayment payment) {
        if (invoice.getEarlyDiscountAmount() <= 0 || invoice.getEarlyDiscountUntil() == null
                || earlyDiscountLine(invoice.getId()).isPresent()) {
            return;
        }
        if (payment.getPaidAt().atZone(properties.zoneId()).toLocalDate().isAfter(invoice.getEarlyDiscountUntil())) {
            return;
        }
        long remaining = invoice.getTotalAmount() - paidAmount(invoice.getId());
        if (remaining <= 0 || remaining > invoice.getEarlyDiscountAmount()) {
            return;
        }
        TuitionInvoiceLine discountLine = line(TuitionInvoiceLine.Type.DISCOUNT,
                "Ưu đãi đóng sớm (trước " + DAY.format(invoice.getEarlyDiscountUntil()) + ")", 1, -remaining);
        discountLine.setInvoiceId(invoice.getId());
        discountLine.setRelatedPaymentId(payment.getId());
        discountLine.setDisplayOrder(lineRepository.findByInvoiceIdOrderByDisplayOrder(invoice.getId()).size());
        lineRepository.save(discountLine);
        invoice.setDiscountAmount(invoice.getDiscountAmount() + remaining);
        invoice.setTotalAmount(invoice.getTotalAmount() - remaining);
    }

    /** The early-payment discount line of an invoice (the only kind of line linked to a payment), if applied. */
    private Optional<TuitionInvoiceLine> earlyDiscountLine(Long invoiceId) {
        return lineRepository.findByInvoiceIdOrderByDisplayOrder(invoiceId).stream()
                .filter(l -> l.getRelatedPaymentId() != null).findFirst();
    }

    /**
     * Removes the early-payment discount line of an invoice, if any, and gives its amount back to the total
     * (total stays subtotal minus discount).
     */
    private void removeEarlyDiscount(TuitionInvoice invoice) {
        Optional<TuitionInvoiceLine> found = earlyDiscountLine(invoice.getId());
        if (found.isEmpty()) {
            return;
        }
        long amount = Math.abs(found.get().getLineAmount());
        lineRepository.delete(found.get());
        lineRepository.flush();
        invoice.setDiscountAmount(Math.max(0, invoice.getDiscountAmount() - amount));
        invoice.setTotalAmount(invoice.getSubtotalAmount() - invoice.getDiscountAmount());
    }

    /**
     * Voids a payment (audited) and recalculates the invoice: the early-payment discount line (if any) is removed,
     * re-evaluated against the latest remaining active payment, and the status is refreshed.
     */
    @Transactional
    public InvoiceResponse voidPayment(Long teacherId, Long invoiceId, Long paymentId, String reason) {
        TuitionInvoice invoice = requireLockedInvoice(teacherId, invoiceId);
        TuitionPayment payment = paymentRepository.findById(paymentId)
                .filter(p -> p.getInvoiceId().equals(invoiceId) && p.getVoidedAt() == null)
                .orElseThrow(() -> ApiException.notFound("khoản thanh toán"));
        payment.setVoidedAt(Instant.now());
        payment.setVoidReason(reason);
        auditLogService.record(teacherId, teacherId, "PAYMENT_VOIDED", "tuition_payments", paymentId,
                Map.of("amount", payment.getAmount()), Map.of("reason", Objects.toString(reason, "")));
        paymentRepository.flush();
        removeEarlyDiscount(invoice);
        refreshPaymentStatus(invoice);
        paymentRepository.findByInvoiceIdAndVoidedAtIsNullOrderByPaidAt(invoiceId).stream()
                .max(Comparator.comparing(TuitionPayment::getPaidAt).thenComparing(TuitionPayment::getId))
                .ifPresent(latest -> {
                    applyEarlyDiscount(invoice, latest);
                    refreshPaymentStatus(invoice);
                });
        return get(teacherId, invoiceId);
    }

    /** Sets ISSUED / PARTIALLY_PAID / PAID from the sum of active payments. */
    private void refreshPaymentStatus(TuitionInvoice invoice) {
        long paid = paidAmount(invoice.getId());
        invoice.setInvoiceStatus(paid >= invoice.getTotalAmount() ? TuitionInvoice.Status.PAID
                : paid > 0 ? TuitionInvoice.Status.PARTIALLY_PAID : TuitionInvoice.Status.ISSUED);
    }

    // ----- helpers -----

    /** Loads an invoice owned by the teacher; 404 otherwise. */
    private TuitionInvoice requireInvoice(Long teacherId, Long invoiceId) {
        return invoiceRepository.findByIdAndTeacherId(invoiceId, teacherId)
                .orElseThrow(() -> ApiException.notFound("phiếu học phí"));
    }

    /**
     * Loads an invoice owned by the teacher with a row lock (status/amount checks before writing payments or voiding must
     * not race with PayOS recording money on the same invoice); 404 otherwise.
     */
    private TuitionInvoice requireLockedInvoice(Long teacherId, Long invoiceId) {
        return invoiceRepository.findWithLockByIdAndTeacherId(invoiceId, teacherId)
                .orElseThrow(() -> ApiException.notFound("phiếu học phí"));
    }

    /** Whether payments can be recorded on the invoice (issued and not fully paid). */
    private static boolean isOpen(TuitionInvoice invoice) {
        return invoice.getInvoiceStatus() == TuitionInvoice.Status.ISSUED
                || invoice.getInvoiceStatus() == TuitionInvoice.Status.PARTIALLY_PAID;
    }

    /** App base URL without trailing slash. */
    private String appUrl() {
        String url = properties.appUrl();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** Rejects the operation unless the invoice has the expected status. */
    private static void requireStatus(TuitionInvoice invoice, TuitionInvoice.Status status, String message) {
        if (invoice.getInvoiceStatus() != status) {
            throw ApiException.badRequest(message);
        }
    }

    /** Saves lines in order and sets subtotal, discount (negative lines, capped at subtotal) and total. */
    private void saveLinesAndTotals(TuitionInvoice invoice, List<TuitionInvoiceLine> lines) {
        long subtotal = 0;
        long discount = 0;
        int order = 0;
        for (TuitionInvoiceLine line : lines) {
            line.setInvoiceId(invoice.getId());
            line.setDisplayOrder(order++);
            if (line.getLineAmount() < 0) {
                discount -= line.getLineAmount();
            } else {
                subtotal += line.getLineAmount();
            }
        }
        lineRepository.saveAll(lines);
        discount = Math.min(discount, subtotal);
        invoice.setSubtotalAmount(subtotal);
        invoice.setDiscountAmount(discount);
        invoice.setTotalAmount(subtotal - discount);
    }

    /** Builds a line from a manual edit; discount lines are always negative. */
    private TuitionInvoiceLine line(InvoiceLineRequest request) {
        long unit = request.lineType() == TuitionInvoiceLine.Type.DISCOUNT ? -Math.abs(request.unitAmount()) : request.unitAmount();
        return line(request.lineType(), request.description(), request.quantity(), unit);
    }

    /** Builds an invoice line with amount = quantity × unit amount. */
    private static TuitionInvoiceLine line(TuitionInvoiceLine.Type type, String description, int quantity, long unitAmount) {
        TuitionInvoiceLine line = new TuitionInvoiceLine();
        line.setLineType(type);
        line.setDescription(description);
        line.setQuantity(quantity);
        line.setUnitAmount(unitAmount);
        line.setLineAmount(quantity * unitAmount);
        return line;
    }

    /** "HP-2026-0001" — per-teacher yearly sequence, row-locked by the upsert. */
    private String nextNumber(Long teacherId, String documentType, String prefix, int year) {
        Integer next = jdbc.sql("""
                        insert into finance.teacher_document_sequences (teacher_id, document_type, sequence_year, last_number)
                        values (?, ?, ?, 1)
                        on conflict (teacher_id, document_type, sequence_year)
                        do update set last_number = finance.teacher_document_sequences.last_number + 1, updated_at = now()
                        returning last_number
                        """)
                .params(teacherId, documentType, year).query(Integer.class).single();
        return "%s-%d-%04d".formatted(prefix, year, next);
    }

    /** Sum of active payments of an invoice. */
    private long paidAmount(Long invoiceId) {
        return paymentRepository.findByInvoiceIdAndVoidedAtIsNullOrderByPaidAt(invoiceId).stream()
                .mapToLong(TuitionPayment::getAmount).sum();
    }

    /**
     * Maps invoices to DTOs with paid/remaining/overdue; {@code withDetails} adds lines, payments, teacher name and
     * VietQR link; payosEnabled is computed with one query for all teachers involved.
     */
    private List<InvoiceResponse> toResponses(List<TuitionInvoice> invoices, boolean withDetails) {
        if (invoices.isEmpty()) {
            return List.of();
        }
        Map<Long, String> classNames = classroomRepository.findAllById(invoices.stream().map(TuitionInvoice::getClassId).distinct().toList())
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Map<Long, Student> students = studentRepository.findAllById(invoices.stream().map(TuitionInvoice::getStudentId).distinct().toList())
                .stream().collect(Collectors.toMap(Student::getId, Function.identity()));
        Map<Long, List<TuitionPayment>> payments = paymentRepository.findByInvoiceIdInAndVoidedAtIsNull(
                invoices.stream().map(TuitionInvoice::getId).toList()).stream()
                .collect(Collectors.groupingBy(TuitionPayment::getInvoiceId));
        LocalDate today = LocalDate.now(properties.zoneId());
        Set<Long> payosTeachers = new HashSet<>(payosAccountRepository.findEnabledTeacherIds(
                invoices.stream().map(TuitionInvoice::getTeacherId).distinct().toList()));
        return invoices.stream().map(i -> {
            List<TuitionPayment> invoicePayments = payments.getOrDefault(i.getId(), List.of());
            long paid = invoicePayments.stream().mapToLong(TuitionPayment::getAmount).sum();
            long remaining = i.getInvoiceStatus() == TuitionInvoice.Status.VOID ? 0 : i.getTotalAmount() - paid;
            boolean overdue = (i.getInvoiceStatus() == TuitionInvoice.Status.ISSUED
                    || i.getInvoiceStatus() == TuitionInvoice.Status.PARTIALLY_PAID)
                    && i.getDueDate() != null && i.getDueDate().isBefore(today);
            Student student = students.get(i.getStudentId());
            List<InvoiceLineResponse> lines = List.of();
            List<PaymentResponse> paymentResponses = List.of();
            String teacherName = null;
            String qr = null;
            PayeeAccountResponse payee = null;
            if (withDetails) {
                lines = lineRepository.findByInvoiceIdOrderByDisplayOrder(i.getId()).stream()
                        .map(l -> new InvoiceLineResponse(l.getId(), l.getLineType(), l.getDescription(), l.getQuantity(),
                                l.getUnitAmount(), l.getLineAmount())).toList();
                paymentResponses = invoicePayments.stream().map(p -> new PaymentResponse(p.getId(), p.getAmount(), p.getPaidAt(),
                        p.getPaymentMethod(), p.getTransactionReference(), p.getNote(), p.getReceiptNumber())).toList();
                teacherName = teacherProfileRepository.findById(i.getTeacherId()).map(TeacherProfile::getFullName).orElse(null);
                if (remaining > 0 && i.getInvoiceStatus() != TuitionInvoice.Status.DRAFT) {
                    Long early = earlyPayable(i, remaining, today);
                    long qrAmount = early != null && early > 0 ? early : remaining;
                    Optional<TeacherBankAccount> account = bankAccountRepository
                            .findFirstByTeacherIdAndDeletedAtIsNullOrderByDefaultAccountDescCreatedAtAsc(i.getTeacherId());
                    if (account.isPresent()) {
                        qr = vietQrUrl(account.get(), qrAmount, i.getInvoiceNumber());
                        payee = new PayeeAccountResponse(account.get().getBankShortName(), account.get().getAccountNumber(),
                                account.get().getAccountHolderName());
                    }
                }
            }
            return new InvoiceResponse(i.getId(), i.getInvoiceNumber(), i.getClassId(), classNames.get(i.getClassId()),
                    i.getEnrollmentId(), i.getStudentId(), student.getDisplayName(), student.hasAccount(), i.getFeeModel(),
                    i.getBillingPeriodStart(), i.getBillingPeriodEnd(), i.getInvoiceStatus(), overdue,
                    i.getSubtotalAmount(), i.getDiscountAmount(), i.getTotalAmount(), paid, remaining, i.getIssuedAt(),
                    i.getDueDate(), i.getNote(), teacherName, qr, lines, paymentResponses, i.getEarlyDiscountAmount(),
                    i.getEarlyDiscountUntil(), earlyPayable(i, remaining, today),
                    payosTeachers.contains(i.getTeacherId()) && isOpen(i) && remaining > 0, payee);
        }).toList();
    }

    /** Amount that settles the invoice today with the early-payment discount, or null when the offer does not apply. */
    private static Long earlyPayable(TuitionInvoice i, long remaining, LocalDate today) {
        boolean open = i.getInvoiceStatus() == TuitionInvoice.Status.ISSUED || i.getInvoiceStatus() == TuitionInvoice.Status.PARTIALLY_PAID;
        if (!open || remaining <= 0 || i.getEarlyDiscountAmount() <= 0 || i.getEarlyDiscountUntil() == null
                || today.isAfter(i.getEarlyDiscountUntil())) {
            return null;
        }
        return Math.max(0, remaining - i.getEarlyDiscountAmount());
    }

    /** Free VietQR image (img.vietqr.io) prefilled with amount and invoice number as transfer content. */
    static String vietQrUrl(TeacherBankAccount account, long amount, String invoiceNumber) {
        return UriComponentsBuilder.fromUriString("https://img.vietqr.io/image/{bin}-{account}-compact2.png")
                .queryParam("amount", amount)
                .queryParam("addInfo", invoiceNumber)
                .queryParam("accountName", account.getAccountHolderName())
                .buildAndExpand(account.getBankBin(), account.getAccountNumber())
                .encode().toUriString();
    }

    /** Formats VND as "1.800.000 đ". */
    private static String money(long amount) {
        return NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " đ";
    }
}
