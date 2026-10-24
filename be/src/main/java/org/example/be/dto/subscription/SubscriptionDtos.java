package org.example.be.dto.subscription;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class SubscriptionDtos {

    /** Holder of nested DTO records; not instantiable. */
    private SubscriptionDtos() {
    }

    /** limits/features are raw JSON from the public view. */
    public record PublicPlanResponse(String planCode, String planName, String description, Long monthlyPrice,
                                     Long yearlyPrice, String limitsJson, String featuresJson) {
    }

    public record TeacherPlanResponse(String planCode, String planName, String billingCycle, Long lockedPriceAmount,
                                      Instant currentPeriodEnd, Map<String, Long> limits, Map<String, Object> usage,
                                      String lapsedPlanName, Instant lapsedAt) {
    }

    public record PlanPriceResponse(Long id, String billingCycle, long priceAmount, Instant effectiveFrom,
                                    Instant announcedAt, boolean cancelled) {
    }

    public record PlanResponse(String planCode, String planName, String description, boolean active,
                               long subscriberCount, Map<String, Long> limits, List<String> features,
                               List<PlanPriceResponse> prices) {
    }

    public record PlanPriceRequest(
            @NotNull @Pattern(regexp = "MONTHLY|YEARLY", message = "Chu kỳ không hợp lệ") String billingCycle,
            @NotNull @PositiveOrZero(message = "Giá không được âm") Long priceAmount,
            LocalDate effectiveFrom) {
    }

    public record BillingAccountResponse(String bankShortName, String accountNumber, String accountHolderName) {
    }

    /**
     * EduScrib's receiving bank account for plan payments (VietQR) entered by the admin, plus the admin's password
     * re-checked before saving. The holder name is normalised (trimmed, single spaces, upper case).
     */
    public record BillingAccountUpdateRequest(
            @NotBlank(message = "Chọn ngân hàng") @Pattern(regexp = "\\d{6}",message = "Mã BIN ngân hàng gồm 6 chữ số") String bankBin,
            @NotBlank(message = "Nhập tên ngân hàng") @Size(max = 50) String bankShortName,
            @NotBlank(message = "Nhập số tài khoản")
            @Pattern(regexp = "[0-9A-Za-z]{4,30}", message = "Số tài khoản chỉ gồm chữ và số (4–30 ký tự)") String accountNumber,
            @NotBlank(message = "Nhập tên chủ tài khoản") @Size(max = 100) String accountHolderName,
            @NotBlank(message = "Nhập mật khẩu để xác nhận") @Size(max = 200) String currentPassword) {
    }

    /**
     * Receiving bank account in effect for the admin screen. source: DATABASE (entered in the app), ENVIRONMENT
     * (eduscrib.billing.*) or NONE (bank fields null); updatedAt: null unless DATABASE; pendingTransferRequests: plan
     * payment requests still PENDING (their VietQR follows the account in effect).
     */
    public record AdminBillingAccountResponse(String source, String bankBin, String bankShortName, String accountNumber,
                                              String accountHolderName, Instant updatedAt, boolean environmentConfigured,
                                              long pendingTransferRequests) {
    }

    /** vietQrUrl only while PENDING and when the EduScrib receiving account is configured. */
    public record PaymentRequestResponse(Long id, Long teacherId, String teacherName, String teacherEmail, String planCode,
                                         String planName, String billingCycle, long amount, String transferReference,
                                         String status, Instant createdAt, Instant confirmedAt, Instant coveredPeriodStart,
                                         Instant coveredPeriodEnd, String adminNote, String transactionReference,
                                         String vietQrUrl,
                                         /** BANK_TRANSFER, PAYMENT_GATEWAY (PayOS, automatic) or MANUAL_BY_ADMIN. */
                                         String paymentMethod,
                                         /** PLAN or STORAGE_ADDON. */
                                         String paymentKind,
                                         /** "Gói Pro · theo tháng" / "Dung lượng Thêm 5 GB · đến dd/MM/yyyy". */
                                         String description,
                                         List<PaymentAddonLineResponse> storageAddonLines) {
    }

    /** One storage add-on line of a payment (lineType: PURCHASE_UNTIL_PLAN_END, PURCHASE_OWN_CYCLE, RENEW_OWN_CYCLE, RENEW_WITH_PLAN). */
    public record PaymentAddonLineResponse(String addonName, long extraBytes, String lineType, long amount) {
    }

    /**
     * billingAccount null = the admin has not configured where teachers transfer money yet; payosEnabled = plans can
     * be paid through EduScrib's PayOS account; storageAddonOffers = add-ons on sale with the caller's price;
     * storageAddons = the caller's add-ons (active + expired within 90 days, newest first, max 20).
     */
    public record BillingResponse(TeacherPlanResponse currentPlan, List<PublicPlanResponse> plans,
                                  List<PaymentRequestResponse> payments, BillingAccountResponse billingAccount,
                                  boolean payosEnabled, List<StorageAddonOfferResponse> storageAddonOffers,
                                  List<TeacherStorageAddonResponse> storageAddons) {
    }

    /** A teacher's pending plan payment, as needed to open a PayOS link for it. */
    public record PendingPlanPayment(Long id, long amount, String transferReference, String planName, String billingCycle) {
    }

    /** storageAddonIds: null = renew every active add-on together with the plan; empty = renew none. */
    public record PlanOrderRequest(
            @NotNull @Pattern(regexp = "BASIC|PRO|STUDIO", message = "Gói không hợp lệ") String planCode,
            @NotNull @Pattern(regexp = "MONTHLY|YEARLY", message = "Chu kỳ không hợp lệ") String billingCycle,
            List<Long> storageAddonIds) {

        /** Order without an explicit add-on choice (every active add-on is renewed with the plan). */
        public PlanOrderRequest(String planCode, String billingCycle) {
            this(planCode, billingCycle, null);
        }
    }

    // ----- usage & storage add-ons -----

    /** used >= limit → full; used > limit → overLimit; limit null = unlimited (both false). */
    public record UsageMetric(long used, Long limit, boolean full, boolean overLimit) {
    }

    /** limitBytes = planLimitBytes + addonBytes (null when the plan is unlimited); nearLimit = used >= 80% of limit. */
    public record StorageUsage(long usedBytes, Long planLimitBytes, long addonBytes, Long limitBytes,
                               long materialBytes, long reportTemplateBytes, long pageImageBytes,
                               boolean nearLimit, boolean full, boolean overLimit) {
    }

    /** overLimit = any of students, classes or storage is over its limit. */
    public record UsageResponse(String planCode, String planName, UsageMetric students, UsageMetric classes,
                                StorageUsage storage, List<TeacherStorageAddonResponse> activeStorageAddons,
                                boolean overLimit) {
    }

    /**
     * status: ACTIVE | EXPIRED | CANCELLED (ACTIVE with period_end <= now is reported EXPIRED); renewsWithPlan = the
     * teacher is on a paid plan, so the add-on is renewed together with it; renewMonthlyPrice/renewYearlyPrice = the
     * current catalog price charged for one more cycle (also for add-ons no longer on sale).
     */
    public record TeacherStorageAddonResponse(Long id, String addonCode, String addonName, long extraBytes,
                                              String billingCycle, long lockedPriceAmount, Instant periodStart,
                                              Instant periodEnd, String status, boolean renewsWithPlan,
                                              Long renewMonthlyPrice, Long renewYearlyPrice) {
    }

    public record PublicStorageAddonResponse(String addonCode, String addonName, long extraBytes, long monthlyPrice,
                                             long yearlyPrice) {
    }

    /**
     * priceUntilPlanEnd/planPeriodEnd: only on a paid plan (prorated price, aligned end); null priceUntilPlanEnd on a
     * paid plan = less than 1 day left.
     */
    public record StorageAddonOfferResponse(String addonCode, String addonName, long extraBytes, long monthlyPrice,
                                            long yearlyPrice, Long priceUntilPlanEnd, Instant planPeriodEnd) {
    }

    public record StorageAddonResponse(Long id, String addonCode, String addonName, long extraBytes, long monthlyPrice,
                                       long yearlyPrice, int displayOrder, boolean active, long activeHolderCount) {
    }

    /** addonCode is required on create and ignored on update; displayOrder/active null = 0/true on create, keep on update. */
    public record StorageAddonRequest(
            @Pattern(regexp = "[A-Z0-9_]{2,30}", message = "Mã chỉ gồm chữ in hoa, số, gạch dưới (2–30 ký tự)") String addonCode,
            @NotBlank(message = "Nhập tên gói dung lượng") @Size(max = 100) String addonName,
            @NotNull @Positive(message = "Dung lượng phải lớn hơn 0") Long extraBytes,
            @NotNull @Positive(message = "Giá tháng phải lớn hơn 0") Long monthlyPrice,
            @NotNull @Positive(message = "Giá năm phải lớn hơn 0") Long yearlyPrice,
            Integer displayOrder,
            Boolean active) {
    }

    /** billingCycle is required only on the Free plan; on a paid plan the add-on follows the plan's period. */
    public record StorageAddonOrderRequest(
            @NotBlank(message = "Chọn gói dung lượng") String addonCode,
            @Pattern(regexp = "MONTHLY|YEARLY", message = "Chu kỳ không hợp lệ") String billingCycle) {
    }

    public record StorageAddonRenewalRequest(
            @NotNull @Pattern(regexp = "MONTHLY|YEARLY", message = "Chu kỳ không hợp lệ") String billingCycle) {
    }

    public record ReviewPaymentRequest(@Size(max = 100) String transactionReference, @Size(max = 500) String note) {
    }
}
