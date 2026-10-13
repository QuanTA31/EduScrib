package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.service.audit.AuditLogService;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.AdjustmentRequest;
import org.example.be.dto.finance.FinanceDtos.AdjustmentResponse;
import org.example.be.dto.finance.FinanceDtos.BankAccountRequest;
import org.example.be.dto.finance.FinanceDtos.BankAccountResponse;
import org.example.be.dto.finance.FinanceDtos.DiscountRequest;
import org.example.be.dto.finance.FinanceDtos.DiscountResponse;
import org.example.be.dto.finance.FinanceDtos.EnrollmentTuitionResponse;
import org.example.be.dto.finance.FinanceDtos.PrepaidBalanceResponse;
import org.example.be.dto.finance.FinanceDtos.StudentTuitionRow;
import org.example.be.dto.finance.FinanceDtos.SurchargeRequest;
import org.example.be.dto.finance.FinanceDtos.SurchargeResponse;
import org.example.be.dto.finance.FinanceDtos.TuitionOverrideRequest;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.entity.finance.EnrollmentSurcharge;
import org.example.be.entity.finance.EnrollmentTuitionOverride;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.SessionCountAdjustment;
import org.example.be.entity.finance.TeacherBankAccount;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionPayment;
import org.example.be.repository.finance.EnrollmentDiscountRepository;
import org.example.be.repository.finance.EnrollmentSurchargeRepository;
import org.example.be.repository.finance.EnrollmentTuitionOverrideRepository;
import org.example.be.repository.finance.SessionCountAdjustmentRepository;
import org.example.be.repository.finance.TeacherBankAccountRepository;
import org.example.be.repository.finance.TuitionInvoiceRepository;
import org.example.be.repository.finance.TuitionPaymentRepository;
import org.example.be.entity.user.Student;
import org.example.be.repository.user.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Per-student tuition: custom fee, fee increases/discounts, +/- sessions, prepaid balance; teacher bank accounts. */
@Service
@RequiredArgsConstructor
public class EnrollmentTuitionService {

    private final EnrollmentDiscountRepository discountRepository;
    private final EnrollmentSurchargeRepository surchargeRepository;
    private final EnrollmentTuitionOverrideRepository overrideRepository;
    private final SessionCountAdjustmentRepository adjustmentRepository;
    private final TeacherBankAccountRepository bankAccountRepository;
    private final TuitionInvoiceRepository invoiceRepository;
    private final TuitionPaymentRepository paymentRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final StudentRepository studentRepository;
    private final TuitionTermsService termsService;
    private final TuitionPolicyService policyService;
    private final PrepaidPackageService prepaidPackageService;
    private final ClassroomAccess access;
    private final AuditLogService auditLogService;
    private final EduscribProperties properties;

    /**
     * Effective tuition of one enrollment: class policy, per-student override, discounts, surcharges, session
     * adjustments and prepaid balance.
     */
    @Transactional(readOnly = true)
    public EnrollmentTuitionResponse enrollmentTuition(Long teacherId, Long enrollmentId) {
        ClassEnrollment enrollment = access.requireEnrollment(teacherId, enrollmentId);
        Classroom classroom = access.requireClass(teacherId, enrollment.getClassId());
        Student student = studentRepository.findById(enrollment.getStudentId()).orElseThrow();
        ClassTuitionPolicy policy = termsService.policyAt(classroom.getId(), today()).orElse(null);
        EnrollmentTuitionOverride override = overrideRepository.findByEnrollmentId(enrollmentId).orElse(null);
        TuitionTerms terms = policy != null ? TuitionTerms.of(policy, override) : null;
        PrepaidBalanceResponse prepaid = prepaidPackageService.balance(enrollment).orElse(null);
        return new EnrollmentTuitionResponse(enrollmentId, classroom.getId(), classroom.getClassName(), student.getDisplayName(),
                policy != null ? policy.getFeeModel() : null,
                policy != null ? policy.getFeeAmount() : null,
                policy != null ? policy.getPackageSessionCount() : null,
                override != null ? override.getCustomFeeAmount() : null,
                terms != null ? terms.feeAmount() : null,
                policy != null && policy.isChargesUnexcusedAbsence(),
                policy != null && policy.isChargesExcusedAbsence(),
                override != null ? override.getChargesUnexcusedAbsence() : null,
                override != null ? override.getChargesExcusedAbsence() : null,
                override != null ? override.getNote() : null,
                discountRepository.findByEnrollmentIdAndDeletedAtIsNullOrderByValidFromDesc(enrollmentId).stream()
                        .map(EnrollmentTuitionService::toDiscount).toList(),
                surchargeRepository.findByEnrollmentIdAndDeletedAtIsNullOrderByValidFromDesc(enrollmentId).stream()
                        .map(EnrollmentTuitionService::toSurcharge).toList(),
                adjustmentRepository.findByEnrollmentIdAndDeletedAtIsNullOrderByEffectiveDateDesc(enrollmentId).stream()
                        .map(EnrollmentTuitionService::toAdjustment).toList(),
                prepaid);
    }

    /** "Tuition by student" overview of every current enrollment (optionally one class). */
    @Transactional(readOnly = true)
    public List<StudentTuitionRow> studentRows(Long teacherId, Long classId) {
        if (classId != null) {
            access.requireClass(teacherId, classId);
        }
        List<ClassEnrollment> enrollments = enrollmentRepository.findByTeacherIdAndDeletedAtIsNull(teacherId).stream()
                .filter(e -> classId == null || e.getClassId().equals(classId))
                .filter(e -> e.getEnrollmentStatus() != ClassEnrollment.Status.WITHDRAWN)
                .toList();
        if (enrollments.isEmpty()) {
            return List.of();
        }
        List<Long> ids = enrollments.stream().map(ClassEnrollment::getId).toList();
        Map<Long, Classroom> classes = classroomRepository.findAllById(enrollments.stream().map(ClassEnrollment::getClassId).distinct().toList())
                .stream().collect(Collectors.toMap(Classroom::getId, Function.identity()));
        Map<Long, Student> students = studentRepository.findAllById(enrollments.stream().map(ClassEnrollment::getStudentId).distinct().toList())
                .stream().collect(Collectors.toMap(Student::getId, Function.identity()));
        Map<Long, EnrollmentTuitionOverride> overrides = overrideRepository.findByEnrollmentIdIn(ids).stream()
                .collect(Collectors.toMap(EnrollmentTuitionOverride::getEnrollmentId, Function.identity()));
        LocalDate today = today();
        Map<Long, Long> discounts = discountRepository.findByEnrollmentIdInAndDeletedAtIsNull(ids).stream()
                .filter(d -> d.getValidUntil() == null || !d.getValidUntil().isBefore(today))
                .collect(Collectors.groupingBy(EnrollmentDiscount::getEnrollmentId, Collectors.counting()));
        Map<Long, Long> surcharges = surchargeRepository.findByEnrollmentIdInAndDeletedAtIsNull(ids).stream()
                .filter(s -> s.getValidUntil() == null || !s.getValidUntil().isBefore(today))
                .collect(Collectors.groupingBy(EnrollmentSurcharge::getEnrollmentId, Collectors.counting()));
        Map<Long, Integer> pending = adjustmentRepository.findByEnrollmentIdInAndAppliedToInvoiceIdIsNullAndDeletedAtIsNull(ids).stream()
                .collect(Collectors.groupingBy(SessionCountAdjustment::getEnrollmentId,
                        Collectors.summingInt(SessionCountAdjustment::getAdjustmentCount)));
        List<TuitionInvoice> open = invoiceRepository.findByTeacherIdAndInvoiceStatusIn(teacherId,
                List.of(TuitionInvoice.Status.ISSUED, TuitionInvoice.Status.PARTIALLY_PAID));
        Map<Long, Long> paid = open.isEmpty() ? Map.of()
                : paymentRepository.findByInvoiceIdInAndVoidedAtIsNull(open.stream().map(TuitionInvoice::getId).toList()).stream()
                .collect(Collectors.groupingBy(TuitionPayment::getInvoiceId, Collectors.summingLong(TuitionPayment::getAmount)));
        Map<Long, Long> unpaid = new HashMap<>();
        open.forEach(i -> unpaid.merge(i.getEnrollmentId(), i.getTotalAmount() - paid.getOrDefault(i.getId(), 0L), Long::sum));
        // Policy in force today for every class, in one query
        Map<Long, ClassTuitionPolicy> policies = policyService.currentPolicies(classes.keySet());

        return enrollments.stream().map(e -> {
            Classroom classroom = classes.get(e.getClassId());
            ClassTuitionPolicy policy = policies.get(e.getClassId());
            EnrollmentTuitionOverride override = overrides.get(e.getId());
            TuitionTerms terms = policy != null ? TuitionTerms.of(policy, override) : null;
            boolean prepaidClass = policy != null && policy.getFeeModel() == FeeModel.PREPAID_PACKAGE;
            Integer prepaidRemaining = prepaidClass
                    ? prepaidPackageService.balance(e).map(PrepaidBalanceResponse::remainingSessions).orElse(null) : null;
            return new StudentTuitionRow(e.getId(), classroom.getId(), classroom.getClassName(), e.getStudentId(),
                    students.get(e.getStudentId()).getDisplayName(), e.getEnrollmentStatus().name(),
                    policy != null ? policy.getFeeModel() : null,
                    policy != null ? policy.getFeeAmount() : null,
                    terms != null ? terms.feeAmount() : null,
                    override != null && override.getCustomFeeAmount() != null,
                    discounts.getOrDefault(e.getId(), 0L).intValue(),
                    surcharges.getOrDefault(e.getId(), 0L).intValue(),
                    prepaidClass ? 0 : pending.getOrDefault(e.getId(), 0),
                    prepaidRemaining,
                    unpaidAmountOf(e.getId(), unpaid));
        }).sorted(Comparator.comparing(StudentTuitionRow::className).thenComparing(StudentTuitionRow::studentName)).toList();
    }

    /** Unpaid amount of the enrollment from the precomputed map, 0 when absent. */
    private static long unpaidAmountOf(Long enrollmentId, Map<Long, Long> unpaid) {
        return unpaid.getOrDefault(enrollmentId, 0L);
    }

    // ----- custom fee / absence rule for one student -----

    /** Sets the student's own fee/absence rules; an empty request removes the override. Changes are audited. */
    @Transactional
    public EnrollmentTuitionResponse setOverride(Long teacherId, Long enrollmentId, TuitionOverrideRequest request) {
        access.requireEnrollment(teacherId, enrollmentId);
        EnrollmentTuitionOverride override = overrideRepository.findByEnrollmentId(enrollmentId).orElse(null);
        Map<String, Object> oldValues = override == null ? Map.of() : overrideValues(override);
        boolean empty = request.customFeeAmount() == null && request.chargesUnexcusedAbsence() == null
                && request.chargesExcusedAbsence() == null && (request.note() == null || request.note().isBlank());
        if (empty) {
            if (override != null) {
                overrideRepository.delete(override);
            }
        } else {
            if (override == null) {
                override = new EnrollmentTuitionOverride();
                override.setTeacherId(teacherId);
                override.setEnrollmentId(enrollmentId);
            }
            override.setCustomFeeAmount(request.customFeeAmount());
            override.setChargesUnexcusedAbsence(request.chargesUnexcusedAbsence());
            override.setChargesExcusedAbsence(request.chargesExcusedAbsence());
            override.setNote(request.note() == null || request.note().isBlank() ? null : request.note().trim());
            overrideRepository.save(override);
        }
        overrideRepository.flush();
        auditLogService.record(teacherId, teacherId, "TUITION_OVERRIDE_CHANGED", "enrollment_tuition_overrides",
                enrollmentId, oldValues, empty ? Map.of() : overrideValues(override));
        enrollmentRepository.findById(enrollmentId).ifPresent(prepaidPackageService::reconcile);
        return enrollmentTuition(teacherId, enrollmentId);
    }

    /** Override fields as a map for the audit log. */
    private static Map<String, Object> overrideValues(EnrollmentTuitionOverride o) {
        Map<String, Object> values = new HashMap<>();
        values.put("customFeeAmount", o.getCustomFeeAmount());
        values.put("chargesUnexcusedAbsence", o.getChargesUnexcusedAbsence());
        values.put("chargesExcusedAbsence", o.getChargesExcusedAbsence());
        return values;
    }

    // ----- discounts (giảm) -----

    /**
     * Adds a discount (percent ≤ 100, fixed VND or free sessions) for a date range; free sessions only on per-session
     * classes (400 otherwise); 404 for another teacher's enrollment.
     */
    @Transactional
    public DiscountResponse addDiscount(Long teacherId, Long enrollmentId, DiscountRequest request) {
        ClassEnrollment enrollment = access.requireEnrollment(teacherId, enrollmentId);
        if (request.discountType() == EnrollmentDiscount.Type.PERCENTAGE && request.discountValue() > 100) {
            throw ApiException.badRequest("Phần trăm giảm tối đa 100%");
        }
        requireValidRange(request.validFrom(), request.validUntil());
        if (request.discountType() == EnrollmentDiscount.Type.FREE_SESSIONS) {
            termsService.requireFreeSessionsAllowed(enrollment.getClassId(), request.validFrom());
        }
        EnrollmentDiscount discount = new EnrollmentDiscount();
        discount.setTeacherId(teacherId);
        discount.setEnrollmentId(enrollmentId);
        discount.setDiscountType(request.discountType());
        discount.setDiscountValue(request.discountValue());
        discount.setReason(blankToNull(request.reason()));
        discount.setValidFrom(request.validFrom());
        discount.setValidUntil(request.validUntil());
        discountRepository.save(discount);
        auditLogService.record(teacherId, teacherId, "DISCOUNT_ADDED", "enrollment_discounts", discount.getId(), null,
                Map.of("type", request.discountType().name(), "value", request.discountValue()));
        return toDiscount(discount);
    }

    /** Soft-deletes a discount owned by the teacher. */
    @Transactional
    public void removeDiscount(Long teacherId, Long discountId) {
        EnrollmentDiscount discount = discountRepository.findByIdAndTeacherIdAndDeletedAtIsNull(discountId, teacherId)
                .orElseThrow(() -> ApiException.notFound("khoản giảm"));
        discount.setDeletedAt(Instant.now());
    }

    // ----- surcharges (tăng) -----

    /** Adds a surcharge (percent ≤ 100 or fixed VND) for a date range. */
    @Transactional
    public SurchargeResponse addSurcharge(Long teacherId, Long enrollmentId, SurchargeRequest request) {
        access.requireEnrollment(teacherId, enrollmentId);
        if (request.surchargeType() == EnrollmentSurcharge.Type.PERCENTAGE && request.surchargeValue() > 100) {
            throw ApiException.badRequest("Phần trăm tăng tối đa 100%");
        }
        requireValidRange(request.validFrom(), request.validUntil());
        EnrollmentSurcharge surcharge = new EnrollmentSurcharge();
        surcharge.setTeacherId(teacherId);
        surcharge.setEnrollmentId(enrollmentId);
        surcharge.setSurchargeType(request.surchargeType());
        surcharge.setSurchargeValue(request.surchargeValue());
        surcharge.setReason(blankToNull(request.reason()));
        surcharge.setValidFrom(request.validFrom());
        surcharge.setValidUntil(request.validUntil());
        surchargeRepository.save(surcharge);
        auditLogService.record(teacherId, teacherId, "SURCHARGE_ADDED", "enrollment_surcharges", surcharge.getId(), null,
                Map.of("type", request.surchargeType().name(), "value", request.surchargeValue()));
        return toSurcharge(surcharge);
    }

    /** Soft-deletes a surcharge owned by the teacher. */
    @Transactional
    public void removeSurcharge(Long teacherId, Long surchargeId) {
        EnrollmentSurcharge surcharge = surchargeRepository.findByIdAndTeacherIdAndDeletedAtIsNull(surchargeId, teacherId)
                .orElseThrow(() -> ApiException.notFound("khoản tăng"));
        surcharge.setDeletedAt(Instant.now());
    }

    // ----- +/- sessions -----

    /**
     * Per-session class: billed at the unit price (default: the student's session fee).
     * Monthly class: the teacher gives the price of one session. Prepaid class: changes the package balance only.
     */
    @Transactional
    public AdjustmentResponse addAdjustment(Long teacherId, Long enrollmentId, AdjustmentRequest request) {
        ClassEnrollment enrollment = access.requireEnrollment(teacherId, enrollmentId);
        if (request.adjustmentCount() == 0) {
            throw ApiException.badRequest("Số buổi điều chỉnh phải khác 0");
        }
        FeeModel model = termsService.policyAt(enrollment.getClassId(), request.effectiveDate())
                .map(ClassTuitionPolicy::getFeeModel)
                .orElseThrow(() -> ApiException.badRequest("Lớp chưa thiết lập học phí"));
        if (model == FeeModel.MONTHLY && request.unitAmount() == null) {
            throw ApiException.badRequest("Lớp học phí theo tháng: nhập đơn giá mỗi buổi thêm/bớt");
        }
        SessionCountAdjustment adjustment = new SessionCountAdjustment();
        adjustment.setTeacherId(teacherId);
        adjustment.setEnrollmentId(enrollmentId);
        adjustment.setAdjustmentCount(request.adjustmentCount());
        adjustment.setUnitAmount(model == FeeModel.PREPAID_PACKAGE ? null : request.unitAmount());
        adjustment.setReason(request.reason().trim());
        adjustment.setEffectiveDate(request.effectiveDate());
        adjustment.setCreatedByUserId(teacherId);
        adjustmentRepository.save(adjustment);
        Map<String, Object> values = new HashMap<>();
        values.put("count", request.adjustmentCount());
        values.put("unitAmount", adjustment.getUnitAmount());
        values.put("reason", request.reason());
        auditLogService.record(teacherId, teacherId, "SESSION_ADJUSTMENT_ADDED", "session_count_adjustments",
                adjustment.getId(), null, values);
        return toAdjustment(adjustment);
    }

    /** Soft-deletes a session adjustment; refused once it has been billed on an invoice. */
    @Transactional
    public void removeAdjustment(Long teacherId, Long adjustmentId) {
        SessionCountAdjustment adjustment = adjustmentRepository.findByIdAndTeacherIdAndDeletedAtIsNull(adjustmentId, teacherId)
                .orElseThrow(() -> ApiException.notFound("điều chỉnh"));
        if (adjustment.getAppliedToInvoiceId() != null) {
            throw ApiException.badRequest("Điều chỉnh đã được tính vào phiếu học phí, hãy xoá/huỷ phiếu trước");
        }
        adjustment.setDeletedAt(Instant.now());
    }

    // ----- bank accounts (VietQR) -----

    /** Teacher's active bank accounts. */
    @Transactional(readOnly = true)
    public List<BankAccountResponse> bankAccounts(Long teacherId) {
        return bankAccountRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAt(teacherId).stream()
                .map(EnrollmentTuitionService::toBank).toList();
    }

    /**
     * Adds a bank account (number without spaces, holder upper-cased); it becomes default when requested or when it is
     * the first one.
     */
    @Transactional
    public BankAccountResponse addBankAccount(Long teacherId, BankAccountRequest request) {
        List<TeacherBankAccount> existing = bankAccountRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAt(teacherId);
        boolean makeDefault = request.defaultAccount() || existing.isEmpty();
        if (makeDefault) {
            existing.forEach(a -> a.setDefaultAccount(false));
            bankAccountRepository.flush();
        }
        TeacherBankAccount account = new TeacherBankAccount();
        account.setTeacherId(teacherId);
        account.setBankBin(request.bankBin().trim());
        account.setBankShortName(request.bankShortName().trim());
        account.setAccountNumber(request.accountNumber().replaceAll("\\s", ""));
        account.setAccountHolderName(request.accountHolderName().trim().toUpperCase());
        account.setDefaultAccount(makeDefault);
        return toBank(bankAccountRepository.save(account));
    }

    /** Makes one account the default and clears the flag on the others. */
    @Transactional
    public void setDefaultBankAccount(Long teacherId, Long accountId) {
        TeacherBankAccount target = bankAccountRepository.findByIdAndTeacherIdAndDeletedAtIsNull(accountId, teacherId)
                .orElseThrow(() -> ApiException.notFound("tài khoản ngân hàng"));
        bankAccountRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAt(teacherId).forEach(a -> a.setDefaultAccount(false));
        bankAccountRepository.flush();
        target.setDefaultAccount(true);
    }

    /**
     * Soft-deletes a bank account and clears its default flag; when it was the default, the oldest remaining account
     * becomes the default so invoices keep their VietQR code.
     */
    @Transactional
    public void removeBankAccount(Long teacherId, Long accountId) {
        TeacherBankAccount account = bankAccountRepository.findByIdAndTeacherIdAndDeletedAtIsNull(accountId, teacherId)
                .orElseThrow(() -> ApiException.notFound("tài khoản ngân hàng"));
        boolean wasDefault = account.isDefaultAccount();
        account.setDefaultAccount(false);
        account.setDeletedAt(Instant.now());
        if (wasDefault) {
            bankAccountRepository.flush();
            bankAccountRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAt(teacherId).stream().findFirst()
                    .ifPresent(next -> next.setDefaultAccount(true));
        }
    }

    // ----- helpers -----

    /** Today in the app time zone. */
    private LocalDate today() {
        return LocalDate.now(properties.zoneId());
    }

    /** Rejects an end date before the start date. */
    private static void requireValidRange(LocalDate from, LocalDate until) {
        if (until != null && until.isBefore(from)) {
            throw ApiException.badRequest("Ngày kết thúc phải sau ngày bắt đầu");
        }
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Maps a discount entity to its DTO. */
    private static DiscountResponse toDiscount(EnrollmentDiscount d) {
        return new DiscountResponse(d.getId(), d.getDiscountType(), d.getDiscountValue(), d.getReason(),
                d.getValidFrom(), d.getValidUntil());
    }

    /** Maps a surcharge entity to its DTO. */
    private static SurchargeResponse toSurcharge(EnrollmentSurcharge s) {
        return new SurchargeResponse(s.getId(), s.getSurchargeType(), s.getSurchargeValue(), s.getReason(),
                s.getValidFrom(), s.getValidUntil());
    }

    /** Maps a session adjustment entity to its DTO. */
    private static AdjustmentResponse toAdjustment(SessionCountAdjustment a) {
        return new AdjustmentResponse(a.getId(), a.getAdjustmentCount(), a.getUnitAmount(), a.getReason(),
                a.getEffectiveDate(), a.getAppliedToInvoiceId());
    }

    /** Maps a bank account entity to its DTO. */
    private static BankAccountResponse toBank(TeacherBankAccount a) {
        return new BankAccountResponse(a.getId(), a.getBankBin(), a.getBankShortName(), a.getAccountNumber(),
                a.getAccountHolderName(), a.isDefaultAccount());
    }
}
