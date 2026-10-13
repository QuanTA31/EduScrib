package org.example.be.dto.finance;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.entity.finance.EnrollmentSurcharge;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.PrepaidSessionPackage;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionInvoiceLine;
import org.example.be.entity.finance.TuitionPayment;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class FinanceDtos {

    /** Holder of nested DTO records; not instantiable. */
    private FinanceDtos() {
    }

    public record TuitionPolicyRequest(
            @NotNull(message = "Chọn cách tính học phí") FeeModel feeModel,
            @NotNull @PositiveOrZero(message = "Học phí không được âm") Long feeAmount,
            @Positive(message = "Số buổi của gói phải lớn hơn 0") Integer packageSessionCount,
            boolean chargesUnexcusedAbsence,
            boolean chargesExcusedAbsence,
            @Min(0) @Max(90) Integer paymentDueDays,
            /** When changing an existing policy: first day the new rule applies (default today). */
            LocalDate effectiveFrom,
            /** Early-payment discount: all three set, or all null for none. */
            ClassTuitionPolicy.DiscountType earlyDiscountType,
            @Positive(message = "Mức ưu đãi phải lớn hơn 0") Long earlyDiscountValue,
            @Min(0) @Max(90) Integer earlyDiscountDays) {

        /** Policy without an early-payment discount (kept for existing callers). */
        public TuitionPolicyRequest(FeeModel feeModel, Long feeAmount, Integer packageSessionCount,
                                    boolean chargesUnexcusedAbsence, boolean chargesExcusedAbsence,
                                    Integer paymentDueDays, LocalDate effectiveFrom) {
            this(feeModel, feeAmount, packageSessionCount, chargesUnexcusedAbsence, chargesExcusedAbsence, paymentDueDays,
                    effectiveFrom, null, null, null);
        }
    }

    public record TuitionPolicyResponse(Long id, FeeModel feeModel, long feeAmount, Integer packageSessionCount,
                                        boolean chargesUnexcusedAbsence, boolean chargesExcusedAbsence,
                                        int paymentDueDays, LocalDate effectiveFrom,
                                        ClassTuitionPolicy.DiscountType earlyDiscountType, Long earlyDiscountValue,
                                        Integer earlyDiscountDays) {
    }

    public record DiscountRequest(
            @NotNull EnrollmentDiscount.Type discountType,
            @NotNull @Positive(message = "Giá trị giảm phải lớn hơn 0") Long discountValue,
            @Size(max = 500) String reason,
            @NotNull(message = "Chọn ngày bắt đầu áp dụng") LocalDate validFrom,
            LocalDate validUntil) {
    }

    public record DiscountResponse(Long id, EnrollmentDiscount.Type discountType, long discountValue, String reason,
                                   LocalDate validFrom, LocalDate validUntil) {
    }

    public record SurchargeRequest(
            @NotNull EnrollmentSurcharge.Type surchargeType,
            @NotNull @Positive(message = "Giá trị tăng phải lớn hơn 0") Long surchargeValue,
            @Size(max = 500) String reason,
            @NotNull(message = "Chọn ngày bắt đầu áp dụng") LocalDate validFrom,
            LocalDate validUntil) {
    }

    public record SurchargeResponse(Long id, EnrollmentSurcharge.Type surchargeType, long surchargeValue, String reason,
                                    LocalDate validFrom, LocalDate validUntil) {
    }

    /** Null fields inherit the class rule. */
    public record TuitionOverrideRequest(
            @PositiveOrZero(message = "Học phí không được âm") Long customFeeAmount,
            Boolean chargesUnexcusedAbsence,
            Boolean chargesExcusedAbsence,
            @Size(max = 500) String note) {
    }

    public record AdjustmentRequest(
            @NotNull @Min(value = -50, message = "Điều chỉnh không hợp lệ") @Max(value = 50, message = "Điều chỉnh không hợp lệ") Integer adjustmentCount,
            /** Price of one session; required for monthly classes, defaults to the session fee otherwise. */
            @PositiveOrZero(message = "Đơn giá không được âm") Long unitAmount,
            @NotBlank(message = "Vui lòng nhập lý do") @Size(max = 500) String reason,
            @NotNull LocalDate effectiveDate) {
    }

    public record AdjustmentResponse(Long id, int adjustmentCount, Long unitAmount, String reason, LocalDate effectiveDate,
                                     Long appliedToInvoiceId) {
    }

    public record PrepaidPackageResponse(Long id, Long invoiceId, int totalSessions, int usedSessions,
                                         LocalDate purchasedOn, PrepaidSessionPackage.Status status) {
    }

    /** remaining = purchased + adjusted - used; negative means sessions taught but not paid yet. */
    public record PrepaidBalanceResponse(int purchasedSessions, int usedSessions, int adjustedSessions,
                                         int remainingSessions, List<PrepaidPackageResponse> packages) {
    }

    /** Invoice generation request; {@code classId} null means every open (ACTIVE/PAUSED) class of the teacher. */
    public record GenerateInvoicesRequest(
            Long classId,
            @NotNull(message = "Chọn kỳ học phí") LocalDate periodStart,
            @NotNull(message = "Chọn kỳ học phí") LocalDate periodEnd) {
    }

    public record InvoiceLineRequest(@NotNull TuitionInvoiceLine.Type lineType,
                                     @NotBlank @Size(max = 300) String description,
                                     @NotNull Integer quantity,
                                     @NotNull Long unitAmount,
                                     Long id) {

        /** Line without an id (a new line, or a client that does not send ids). */
        public InvoiceLineRequest(TuitionInvoiceLine.Type lineType, String description, Integer quantity, Long unitAmount) {
            this(lineType, description, quantity, unitAmount, null);
        }
    }

    public record UpdateDraftRequest(@NotEmpty @Valid List<InvoiceLineRequest> lines, String note) {
    }

    public record VoidRequest(@Size(max = 500) String reason) {
    }

    public record PaymentRequest(
            @NotNull @Positive(message = "Số tiền phải lớn hơn 0") Long amount,
            Instant paidAt,
            @NotNull TuitionPayment.Method paymentMethod,
            @Size(max = 100) String transactionReference,
            @Size(max = 500) String note) {
    }

    public record InvoiceLineResponse(Long id, TuitionInvoiceLine.Type lineType, String description, int quantity,
                                      long unitAmount, long lineAmount) {
    }

    public record PaymentResponse(Long id, long amount, Instant paidAt, TuitionPayment.Method paymentMethod,
                                  String transactionReference, String note, String receiptNumber) {
    }

    public record InvoiceResponse(Long id, String invoiceNumber, Long classId, String className, Long enrollmentId,
                                  Long studentId, String studentName, boolean studentHasAccount, FeeModel feeModel,
                                  LocalDate periodStart, LocalDate periodEnd, TuitionInvoice.Status status,
                                  boolean overdue, long subtotalAmount, long discountAmount, long totalAmount,
                                  long paidAmount, long remainingAmount, Instant issuedAt, LocalDate dueDate,
                                  String note, String teacherName, String vietQrUrl, List<InvoiceLineResponse> lines,
                                  List<PaymentResponse> payments, long earlyDiscountAmount, LocalDate earlyDiscountUntil,
                                  /** Amount to pay today to earn the early discount; null when it is not available. */
                                  Long earlyPayableAmount,
                                  /** The teacher's PayOS is active and the invoice is open with money left to pay. */
                                  boolean payosEnabled,
                                  /** Bank account to transfer to; null whenever vietQrUrl is null. */
                                  PayeeAccountResponse payee) {
    }

    /** Bank account the student transfers to (same values as encoded in the VietQR image URL). */
    public record PayeeAccountResponse(String bankShortName, String accountNumber, String accountHolderName) {
    }

    /**
     * Invoice shown on the public payment page (/pay/:token): enough for the invoice document, without internal
     * student/teacher ids or the payment list.
     */
    public record PublicInvoiceResponse(String invoiceNumber, String teacherName, String className, String studentName,
                                        LocalDate periodStart, LocalDate periodEnd, TuitionInvoice.Status status,
                                        boolean overdue, long subtotalAmount, long discountAmount, long totalAmount,
                                        long paidAmount, long remainingAmount, LocalDate dueDate, String note,
                                        String vietQrUrl, List<InvoiceLineResponse> lines, long earlyDiscountAmount,
                                        LocalDate earlyDiscountUntil, Long earlyPayableAmount, boolean payosEnabled,
                                        PayeeAccountResponse payee) {
    }

    /** Outcome of an automatic (PayOS) payment: paymentId null ⇔ rejected, with the reason. */
    public record GatewayPaymentResult(Long paymentId, String receiptNumber, String rejectReason) {

        /** Whether the payment was recorded. */
        public boolean recorded() {
            return paymentId != null;
        }
    }

    /** Totals of a collection period (month) for the tuition screen cards. */
    public record InvoiceSummaryResponse(LocalDate month, int invoiceCount, long billedAmount, long receivedAmount,
                                         long unpaidAmount, int unpaidCount, long overdueAmount, int overdueCount,
                                         int paidCount, int draftCount, int collectedPercent) {
    }

    /** Generation result of one class: drafts created, enrollments skipped, and whether it has no tuition policy. */
    public record ClassGenerateResult(Long classId, String className, int created, int skipped, boolean noPolicy) {
    }

    public record GenerateInvoicesResponse(int created, int skipped, List<InvoiceResponse> invoices, int skippedExisting,
                                           int skippedPaused, int skippedNoCharge, int skippedPackageBalance,
                                           List<ClassGenerateResult> classes) {
    }

    public record BankAccountRequest(
            @NotBlank(message = "Chọn ngân hàng") @Size(max = 8) String bankBin,
            @NotBlank @Size(max = 50) String bankShortName,
            @NotBlank(message = "Nhập số tài khoản") @Size(max = 30) String accountNumber,
            @NotBlank(message = "Nhập tên chủ tài khoản") @Size(max = 150) String accountHolderName,
            boolean defaultAccount) {
    }

    public record BankAccountResponse(Long id, String bankBin, String bankShortName, String accountNumber,
                                      String accountHolderName, boolean defaultAccount) {
    }

    public record EnrollmentTuitionResponse(Long enrollmentId, Long classId, String className, String studentName,
                                            FeeModel feeModel, Long classFeeAmount, Integer packageSessionCount,
                                            Long customFeeAmount, Long effectiveFeeAmount,
                                            boolean classChargesUnexcusedAbsence, boolean classChargesExcusedAbsence,
                                            Boolean overrideChargesUnexcusedAbsence, Boolean overrideChargesExcusedAbsence,
                                            String overrideNote,
                                            List<DiscountResponse> discounts, List<SurchargeResponse> surcharges,
                                            List<AdjustmentResponse> adjustments, PrepaidBalanceResponse prepaid) {
    }

    public record ReminderSettingsRequest(
            boolean enabled,
            @Min(0) @Max(30) int daysBeforeDue,
            @Min(0) @Max(60) int firstOverdueAfterDays,
            @Min(1) @Max(60) int repeatOverdueEveryDays,
            @Min(0) @Max(10) int maxOverdueReminders) {
    }

    /** emailIncluded: the teacher's plan sends reminders by email too (otherwise in-app only). */
    public record ReminderSettingsResponse(boolean enabled, int daysBeforeDue, int firstOverdueAfterDays,
                                           int repeatOverdueEveryDays, int maxOverdueReminders, boolean emailIncluded) {
    }

    /** One row of the "tuition by student" list. */
    public record StudentTuitionRow(Long enrollmentId, Long classId, String className, Long studentId,
                                    String studentName, String enrollmentStatus, FeeModel feeModel,
                                    Long classFeeAmount, Long effectiveFeeAmount, boolean customFee,
                                    int activeDiscounts, int activeSurcharges, int pendingAdjustmentSessions,
                                    Integer prepaidRemainingSessions, long unpaidAmount) {
    }
}
