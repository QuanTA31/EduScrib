package org.example.be.controller.subscription;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.dto.AuthDtos.PasswordConfirmationRequest;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.util.Downloads;
import org.example.be.dto.subscription.SubscriptionDtos.AdminBillingAccountResponse;
import org.example.be.dto.subscription.SubscriptionDtos.BillingAccountUpdateRequest;
import org.example.be.dto.subscription.SubscriptionDtos.BillingResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentRequestResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PlanOrderRequest;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.dto.subscription.SubscriptionDtos.ReviewPaymentRequest;
import org.example.be.dto.subscription.SubscriptionDtos.PlanResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PublicPlanResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PublicStorageAddonResponse;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonOrderRequest;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonRenewalRequest;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonRequest;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonResponse;
import org.example.be.dto.subscription.SubscriptionDtos.TeacherPlanResponse;
import org.example.be.dto.subscription.SubscriptionDtos.UsageResponse;
import org.example.be.service.subscription.BillingAccountService;
import org.example.be.service.subscription.PlanQuotaService;
import org.example.be.service.subscription.StorageAddonService;
import org.example.be.service.subscription.SubscriptionBillingService;
import org.example.be.service.subscription.SubscriptionService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;
    private final SubscriptionBillingService billingService;
    private final PlanQuotaService planQuotaService;
    private final StorageAddonService storageAddonService;
    private final BillingAccountService billingAccountService;

    /** GET /api/v1/public/plans — public; active plans with current prices, limits and features (pricing page). */
    @GetMapping("/api/v1/public/plans")
    public List<PublicPlanResponse> publicPlans() {
        return subscriptionService.publicPlans();
    }

    /** GET /api/v1/teacher/subscription — teacher only; current plan, limits and usage counters. */
    @GetMapping("/api/v1/teacher/subscription")
    public TeacherPlanResponse teacherPlan() {
        return subscriptionService.teacherPlan(AuthenticatedUser.currentUserId());
    }

    /** GET /api/v1/admin/plans — admin only; all plans with prices, limits, features and subscriber counts. */
    @GetMapping("/api/v1/admin/plans")
    public List<PlanResponse> adminPlans() {
        return subscriptionService.adminPlans();
    }

    /**
     * POST /api/v1/admin/plans/{planCode}/prices — admin only; schedules a new price (at least 30 days ahead) and
     * notifies subscribers.
     */
    @PostMapping("/api/v1/admin/plans/{planCode}/prices")
    public PlanResponse addPrice(@PathVariable String planCode, @Valid @RequestBody PlanPriceRequest request) {
        return subscriptionService.addPrice(AuthenticatedUser.currentUserId(), planCode, request);
    }

    /**
     * PUT /api/v1/admin/plans/{planCode}/limits — admin only; upserts plan limits (null = unlimited; MAX_STORAGE_BYTES
     * in bytes); 400 for an unknown code or a negative value.
     */
    @PutMapping("/api/v1/admin/plans/{planCode}/limits")
    public PlanResponse updateLimits(@PathVariable String planCode, @RequestBody Map<String, Long> limits) {
        return subscriptionService.updateLimits(AuthenticatedUser.currentUserId(), planCode, limits);
    }

    /** PUT /api/v1/admin/plans/{planCode}/features — admin only; replaces the enabled feature codes of a plan. */
    @PutMapping("/api/v1/admin/plans/{planCode}/features")
    public PlanResponse updateFeatures(@PathVariable String planCode, @RequestBody List<String> features) {
        return subscriptionService.updateFeatures(AuthenticatedUser.currentUserId(), planCode, features);
    }

    // ----- buying / renewing a plan -----

    /**
     * GET /api/v1/teacher/billing — teacher only; current plan, plans, own payment history and the bank account to pay.
     */
    @GetMapping("/api/v1/teacher/billing")
    public BillingResponse billing() {
        return billingService.billing(AuthenticatedUser.currentUserId());
    }

    /**
     * POST /api/v1/teacher/billing/requests — teacher only; creates a pending plan purchase/renewal with a VietQR
     * transfer reference, renewing the caller's storage add-ons with it (storageAddonIds null = all in force, [] =
     * none; 404 when an id is not the caller's add-on in force).
     */
    @PostMapping("/api/v1/teacher/billing/requests")
    public PaymentRequestResponse requestPlan(@Valid @RequestBody PlanOrderRequest request) {
        return billingService.requestPlan(AuthenticatedUser.currentUserId(), request.planCode(), request.billingCycle(),
                request.storageAddonIds());
    }

    /**
     * POST /api/v1/teacher/billing/storage-addon-requests — teacher only; creates a pending storage add-on purchase
     * (until the paid plan period end at a prorated price, or for its own cycle on Free); 404 when not on sale.
     */
    @PostMapping("/api/v1/teacher/billing/storage-addon-requests")
    public PaymentRequestResponse requestStorageAddon(@Valid @RequestBody StorageAddonOrderRequest request) {
        return billingService.requestStorageAddon(AuthenticatedUser.currentUserId(), request.addonCode(), request.billingCycle());
    }

    /**
     * POST /api/v1/teacher/billing/storage-addons/{teacherAddonId}/renewal-requests — teacher only; renews the caller's
     * add-on for its own cycle (Free plan only); 404 if the add-on belongs to another teacher.
     */
    @PostMapping("/api/v1/teacher/billing/storage-addons/{teacherAddonId}/renewal-requests")
    public PaymentRequestResponse renewStorageAddon(@PathVariable Long teacherAddonId,
                                                    @Valid @RequestBody StorageAddonRenewalRequest request) {
        return billingService.requestStorageAddonRenewal(AuthenticatedUser.currentUserId(), teacherAddonId, request.billingCycle());
    }

    /** GET /api/v1/teacher/usage — teacher only; the caller's students, open classes and storage against the plan limits. */
    @GetMapping("/api/v1/teacher/usage")
    public UsageResponse usage() {
        return planQuotaService.usage(AuthenticatedUser.currentUserId());
    }

    /** GET /api/v1/public/storage-addons — public; storage add-ons on sale with monthly/yearly prices. */
    @GetMapping("/api/v1/public/storage-addons")
    public List<PublicStorageAddonResponse> publicStorageAddons() {
        return storageAddonService.publicAddons();
    }

    /** GET /api/v1/admin/storage-addons — admin only; every storage add-on of the catalog with its active holders. */
    @GetMapping("/api/v1/admin/storage-addons")
    public List<StorageAddonResponse> adminStorageAddons() {
        return storageAddonService.adminAddons();
    }

    /** POST /api/v1/admin/storage-addons — admin only; creates a storage add-on (409 when the code exists). */
    @PostMapping("/api/v1/admin/storage-addons")
    public StorageAddonResponse createStorageAddon(@Valid @RequestBody StorageAddonRequest request) {
        return storageAddonService.create(AuthenticatedUser.currentUserId(), request);
    }

    /** PUT /api/v1/admin/storage-addons/{addonId} — admin only; edits a storage add-on (code unchanged); 404 when unknown. */
    @PutMapping("/api/v1/admin/storage-addons/{addonId}")
    public StorageAddonResponse updateStorageAddon(@PathVariable Long addonId, @Valid @RequestBody StorageAddonRequest request) {
        return storageAddonService.update(AuthenticatedUser.currentUserId(), addonId, request);
    }

    /** GET /api/v1/admin/billing-account — admin only; receiving bank account in effect for plan payments (VietQR). */
    @GetMapping("/api/v1/admin/billing-account")
    public AdminBillingAccountResponse billingAccount() {
        return billingAccountService.adminView();
    }

    /**
     * PUT /api/v1/admin/billing-account — admin only; re-checks the admin's password and saves the receiving bank
     * account (takes precedence over the environment values; audited); 400 on a wrong password, 423 while locked.
     */
    @PutMapping("/api/v1/admin/billing-account")
    public AdminBillingAccountResponse saveBillingAccount(@Valid @RequestBody BillingAccountUpdateRequest request) {
        return billingAccountService.save(AuthenticatedUser.currentUserId(), request);
    }

    /**
     * POST /api/v1/admin/billing-account/reset — admin only; re-checks the password and deletes the account entered in
     * the app (the environment values apply again); 404 if none is stored.
     */
    @PostMapping("/api/v1/admin/billing-account/reset")
    public AdminBillingAccountResponse resetBillingAccount(@Valid @RequestBody PasswordConfirmationRequest request) {
        return billingAccountService.reset(AuthenticatedUser.currentUserId(), request.currentPassword());
    }

    /**
     * DELETE /api/v1/teacher/billing/requests/{paymentId} — teacher only; cancels the teacher's own pending request.
     */
    @DeleteMapping("/api/v1/teacher/billing/requests/{paymentId}")
    public void cancelRequest(@PathVariable Long paymentId) {
        billingService.cancelRequest(AuthenticatedUser.currentUserId(), paymentId);
    }

    /** GET /api/v1/admin/subscription-payments — admin only; plan payment requests (pending only by default). */
    @GetMapping("/api/v1/admin/subscription-payments")
    public List<PaymentRequestResponse> adminPayments(@RequestParam(defaultValue = "true") boolean pendingOnly,
                                                      @RequestParam(required = false) String status,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month) {
        if (status != null || month != null) {
            return billingService.adminPayments(status, month);
        }
        return billingService.adminPayments(pendingOnly);
    }

    /** GET /api/v1/admin/subscription-payments/export — admin only; plan payments filtered by status and month as Excel. */
    @GetMapping("/api/v1/admin/subscription-payments/export")
    public ResponseEntity<byte[]> exportPayments(@RequestParam(required = false) String status,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month) {
        return Downloads.attachment(billingService.exportPayments(status, month), Downloads.XLSX, "thanh-toan-goi.xlsx");
    }

    /**
     * POST /api/v1/admin/subscription-payments/{paymentId}/confirm — admin only; confirms the transfer and activates or
     * extends the plan.
     */
    @PostMapping("/api/v1/admin/subscription-payments/{paymentId}/confirm")
    public PaymentRequestResponse confirmPayment(@PathVariable Long paymentId, @Valid @RequestBody ReviewPaymentRequest request) {
        return billingService.confirm(AuthenticatedUser.currentUserId(), paymentId, request.transactionReference());
    }

    /**
     * POST /api/v1/admin/subscription-payments/{paymentId}/reject — admin only; rejects a pending request with a
     * reason.
     */
    @PostMapping("/api/v1/admin/subscription-payments/{paymentId}/reject")
    public PaymentRequestResponse rejectPayment(@PathVariable Long paymentId, @Valid @RequestBody ReviewPaymentRequest request) {
        return billingService.reject(AuthenticatedUser.currentUserId(), paymentId, request.note());
    }
}
