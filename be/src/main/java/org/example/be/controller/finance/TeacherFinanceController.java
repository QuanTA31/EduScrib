package org.example.be.controller.finance;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.dto.finance.FinanceDtos.AdjustmentRequest;
import org.example.be.dto.finance.FinanceDtos.AdjustmentResponse;
import org.example.be.dto.finance.FinanceDtos.BankAccountRequest;
import org.example.be.dto.finance.FinanceDtos.BankAccountResponse;
import org.example.be.dto.finance.FinanceDtos.DiscountRequest;
import org.example.be.dto.finance.FinanceDtos.DiscountResponse;
import org.example.be.dto.finance.FinanceDtos.EnrollmentTuitionResponse;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceSummaryResponse;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyResponse;
import org.example.be.dto.finance.FinanceDtos.PaymentRequest;
import org.example.be.dto.finance.FinanceDtos.ReminderSettingsRequest;
import org.example.be.dto.finance.FinanceDtos.ReminderSettingsResponse;
import org.example.be.dto.finance.FinanceDtos.StudentTuitionRow;
import org.example.be.dto.finance.FinanceDtos.SurchargeRequest;
import org.example.be.dto.finance.FinanceDtos.SurchargeResponse;
import org.example.be.dto.finance.FinanceDtos.TuitionOverrideRequest;
import org.example.be.dto.finance.FinanceDtos.UpdateDraftRequest;
import org.example.be.dto.finance.FinanceDtos.VoidRequest;
import org.example.be.dto.payment.PayosDtos.PaymentLinkResponse;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.service.finance.ClassDiscountService;
import org.example.be.service.finance.EnrollmentTuitionService;
import org.example.be.service.finance.InvoicePdfService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.finance.PaymentReminderService;
import org.example.be.service.finance.TuitionPolicyService;
import org.example.be.config.EduscribProperties;
import org.springframework.format.annotation.DateTimeFormat;
import org.example.be.util.Downloads;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/teacher")
@RequiredArgsConstructor
public class TeacherFinanceController {

    private final InvoiceService invoiceService;
    private final EnrollmentTuitionService tuitionService;
    private final ClassDiscountService classDiscountService;
    private final InvoicePdfService pdfService;
    private final TuitionPolicyService policyService;
    private final EduscribProperties properties;
    private final PaymentReminderService reminderService;

    /** GET /api/v1/teacher/invoices — teacher only; tuition invoices filtered by class, status and overdue flag. */
    @GetMapping("/invoices")
    public List<InvoiceResponse> invoices(@RequestParam(required = false) Long classId,
                                          @RequestParam(required = false) TuitionInvoice.Status status,
                                          @RequestParam(required = false) Boolean overdue,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month) {
        return invoiceService.search(teacherId(), classId, status, overdue, month);
    }

    /**
     * GET /api/v1/teacher/invoices/summary — teacher only; billed / received / unpaid / overdue totals of a month
     * (default: this month), optionally for one class.
     */
    @GetMapping("/invoices/summary")
    public InvoiceSummaryResponse invoiceSummary(@RequestParam(required = false) Long classId,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month) {
        return invoiceService.summary(teacherId(), classId, month != null ? month : LocalDate.now(properties.zoneId()));
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/tuition-policy/copy-from/{sourceClassId} — teacher only; applies another
     * class's current tuition policy (including the early-payment discount) to this class.
     */
    @PostMapping("/classes/{classId}/tuition-policy/copy-from/{sourceClassId}")
    public TuitionPolicyResponse copyTuitionPolicy(@PathVariable Long classId, @PathVariable Long sourceClassId) {
        return policyService.copyPolicy(teacherId(), classId, sourceClassId);
    }

    /** GET /api/v1/teacher/invoices/export — teacher only; downloads the filtered invoice list as Excel. */
    @GetMapping("/invoices/export")
    public ResponseEntity<byte[]> exportInvoices(@RequestParam(required = false) Long classId,
                                                 @RequestParam(required = false) TuitionInvoice.Status status) {
        return Downloads.attachment(invoiceService.exportExcel(teacherId(), classId, status), Downloads.XLSX, "hoc-phi.xlsx");
    }

    /**
     * GET /api/v1/teacher/invoices/{invoiceId}/pdf — teacher only; invoice PDF with VietQR (404 for other teachers'
     * invoices).
     */
    @GetMapping("/invoices/{invoiceId}/pdf")
    public ResponseEntity<byte[]> invoicePdf(@PathVariable Long invoiceId) {
        InvoiceResponse invoice = invoiceService.get(teacherId(), invoiceId);
        return Downloads.inline(pdfService.render(invoice, null), MediaType.APPLICATION_PDF,
                invoice.invoiceNumber() + ".pdf");
    }

    /**
     * GET /api/v1/teacher/invoices/{invoiceId}/payments/{paymentId}/receipt — teacher only; receipt PDF for one
     * payment.
     */
    @GetMapping("/invoices/{invoiceId}/payments/{paymentId}/receipt")
    public ResponseEntity<byte[]> receiptPdf(@PathVariable Long invoiceId, @PathVariable Long paymentId) {
        InvoiceResponse invoice = invoiceService.get(teacherId(), invoiceId);
        return Downloads.inline(pdfService.render(invoice, paymentId), MediaType.APPLICATION_PDF,
                "phieu-thu-" + paymentId + ".pdf");
    }

    /** GET /api/v1/teacher/payment-reminder-settings — teacher only; automatic tuition reminder settings. */
    @GetMapping("/payment-reminder-settings")
    public ReminderSettingsResponse reminderSettings() {
        return reminderService.settings(teacherId());
    }

    /** PUT /api/v1/teacher/payment-reminder-settings — teacher only; updates the reminder schedule. */
    @PutMapping("/payment-reminder-settings")
    public ReminderSettingsResponse updateReminderSettings(@Valid @RequestBody ReminderSettingsRequest request) {
        return reminderService.updateSettings(teacherId(), request);
    }

    /** GET /api/v1/teacher/invoices/{invoiceId} — teacher only; invoice with lines, payments and VietQR link. */
    @GetMapping("/invoices/{invoiceId}")
    public InvoiceResponse invoice(@PathVariable Long invoiceId) {
        return invoiceService.get(teacherId(), invoiceId);
    }

    /**
     * POST /api/v1/teacher/invoices/generate — teacher only; creates draft invoices for a billing period, for one class
     * or, when {@code classId} is null, for every open (ACTIVE/PAUSED) class of the caller; 404 if the given class
     * belongs to another teacher.
     */
    @PostMapping("/invoices/generate")
    public GenerateInvoicesResponse generate(@Valid @RequestBody GenerateInvoicesRequest request) {
        return invoiceService.generate(teacherId(), request);
    }

    /** PUT /api/v1/teacher/invoices/{invoiceId} — teacher only; replaces the lines and note of a draft invoice. */
    @PutMapping("/invoices/{invoiceId}")
    public InvoiceResponse updateDraft(@PathVariable Long invoiceId, @Valid @RequestBody UpdateDraftRequest request) {
        return invoiceService.updateDraft(teacherId(), invoiceId, request);
    }

    /** DELETE /api/v1/teacher/invoices/{invoiceId} — teacher only; deletes a draft invoice. */
    @DeleteMapping("/invoices/{invoiceId}")
    public void deleteDraft(@PathVariable Long invoiceId) {
        invoiceService.deleteDraft(teacherId(), invoiceId);
    }

    /**
     * POST /api/v1/teacher/invoices/{invoiceId}/issue — teacher only; issues a draft invoice and notifies the student.
     */
    @PostMapping("/invoices/{invoiceId}/issue")
    public InvoiceResponse issue(@PathVariable Long invoiceId) {
        return invoiceService.issue(teacherId(), invoiceId);
    }

    /**
     * POST /api/v1/teacher/invoices/issue-drafts — teacher only; issues every draft (optionally of one class) and
     * returns the count.
     */
    @PostMapping("/invoices/issue-drafts")
    public Map<String, Integer> issueDrafts(@RequestParam(required = false) Long classId) {
        return Map.of("issued", invoiceService.issueAllDrafts(teacherId(), classId));
    }

    /**
     * POST /api/v1/teacher/invoices/{invoiceId}/payment-link — teacher only; public PayOS payment page URL of an open
     * invoice (same URL on every call); 404 if the invoice belongs to another teacher, 400 if PayOS is not active.
     */
    @PostMapping("/invoices/{invoiceId}/payment-link")
    public PaymentLinkResponse paymentLink(@PathVariable Long invoiceId) {
        return invoiceService.paymentLink(teacherId(), invoiceId);
    }

    /** POST /api/v1/teacher/invoices/{invoiceId}/void — teacher only; voids an invoice without payments. */
    @PostMapping("/invoices/{invoiceId}/void")
    public InvoiceResponse voidInvoice(@PathVariable Long invoiceId, @Valid @RequestBody VoidRequest request) {
        return invoiceService.voidInvoice(teacherId(), invoiceId, request.reason());
    }

    /**
     * POST /api/v1/teacher/invoices/{invoiceId}/payments — teacher only; records a (partial) payment and issues a
     * receipt.
     */
    @PostMapping("/invoices/{invoiceId}/payments")
    public InvoiceResponse recordPayment(@PathVariable Long invoiceId, @Valid @RequestBody PaymentRequest request) {
        return invoiceService.recordPayment(teacherId(), invoiceId, request);
    }

    /**
     * POST /api/v1/teacher/invoices/{invoiceId}/payments/{paymentId}/void — teacher only; voids a payment and
     * recalculates the invoice status.
     */
    @PostMapping("/invoices/{invoiceId}/payments/{paymentId}/void")
    public InvoiceResponse voidPayment(@PathVariable Long invoiceId, @PathVariable Long paymentId,
                                       @Valid @RequestBody VoidRequest request) {
        return invoiceService.voidPayment(teacherId(), invoiceId, paymentId, request.reason());
    }

    /**
     * GET /api/v1/teacher/enrollments/{enrollmentId}/tuition — teacher only; effective tuition of one student in one
     * class.
     */
    @GetMapping("/enrollments/{enrollmentId}/tuition")
    public EnrollmentTuitionResponse enrollmentTuition(@PathVariable Long enrollmentId) {
        return tuitionService.enrollmentTuition(teacherId(), enrollmentId);
    }

    /** GET /api/v1/teacher/tuition/students — teacher only; per-student tuition overview ("Theo học viên" tab). */
    @GetMapping("/tuition/students")
    public List<StudentTuitionRow> studentRows(@RequestParam(required = false) Long classId) {
        return tuitionService.studentRows(teacherId(), classId);
    }

    /**
     * PUT /api/v1/teacher/enrollments/{enrollmentId}/tuition-override — teacher only; sets or clears the student's own
     * fee and absence rules.
     */
    @PutMapping("/enrollments/{enrollmentId}/tuition-override")
    public EnrollmentTuitionResponse setOverride(@PathVariable Long enrollmentId,
                                                 @Valid @RequestBody TuitionOverrideRequest request) {
        return tuitionService.setOverride(teacherId(), enrollmentId, request);
    }

    /**
     * POST /api/v1/teacher/enrollments/{enrollmentId}/package-invoice — teacher only; creates a draft invoice for one
     * more prepaid package.
     */
    @PostMapping("/enrollments/{enrollmentId}/package-invoice")
    public InvoiceResponse createPackageInvoice(@PathVariable Long enrollmentId) {
        return invoiceService.createPackageInvoice(teacherId(), enrollmentId);
    }

    /**
     * POST /api/v1/teacher/enrollments/{enrollmentId}/surcharges — teacher only; adds a fee increase for a date range.
     */
    @PostMapping("/enrollments/{enrollmentId}/surcharges")
    public SurchargeResponse addSurcharge(@PathVariable Long enrollmentId, @Valid @RequestBody SurchargeRequest request) {
        return tuitionService.addSurcharge(teacherId(), enrollmentId, request);
    }

    /** DELETE /api/v1/teacher/surcharges/{surchargeId} — teacher only; removes a fee increase. */
    @DeleteMapping("/surcharges/{surchargeId}")
    public void removeSurcharge(@PathVariable Long surchargeId) {
        tuitionService.removeSurcharge(teacherId(), surchargeId);
    }

    /** POST /api/v1/teacher/enrollments/{enrollmentId}/discounts — teacher only; adds a discount for a date range. */
    @PostMapping("/enrollments/{enrollmentId}/discounts")
    public DiscountResponse addDiscount(@PathVariable Long enrollmentId, @Valid @RequestBody DiscountRequest request) {
        return tuitionService.addDiscount(teacherId(), enrollmentId, request);
    }

    /** GET /api/v1/teacher/classes/{classId}/discounts — teacher only; class-wide discounts (404 for another class). */
    @GetMapping("/classes/{classId}/discounts")
    public List<DiscountResponse> classDiscounts(@PathVariable Long classId) {
        return classDiscountService.list(teacherId(), classId);
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/discounts — teacher only; adds a discount for every student of the class,
     * applied to invoices created afterwards whose period overlaps the dates.
     */
    @PostMapping("/classes/{classId}/discounts")
    public DiscountResponse addClassDiscount(@PathVariable Long classId, @Valid @RequestBody DiscountRequest request) {
        return classDiscountService.add(teacherId(), classId, request);
    }

    /** DELETE /api/v1/teacher/class-discounts/{discountId} — teacher only; removes a class-wide discount. */
    @DeleteMapping("/class-discounts/{discountId}")
    public void removeClassDiscount(@PathVariable Long discountId) {
        classDiscountService.remove(teacherId(), discountId);
    }

    /** DELETE /api/v1/teacher/discounts/{discountId} — teacher only; removes a discount. */
    @DeleteMapping("/discounts/{discountId}")
    public void removeDiscount(@PathVariable Long discountId) {
        tuitionService.removeDiscount(teacherId(), discountId);
    }

    /**
     * POST /api/v1/teacher/enrollments/{enrollmentId}/adjustments — teacher only; adds or removes sessions for billing.
     */
    @PostMapping("/enrollments/{enrollmentId}/adjustments")
    public AdjustmentResponse addAdjustment(@PathVariable Long enrollmentId, @Valid @RequestBody AdjustmentRequest request) {
        return tuitionService.addAdjustment(teacherId(), enrollmentId, request);
    }

    /**
     * DELETE /api/v1/teacher/adjustments/{adjustmentId} — teacher only; removes a session adjustment not yet billed.
     */
    @DeleteMapping("/adjustments/{adjustmentId}")
    public void removeAdjustment(@PathVariable Long adjustmentId) {
        tuitionService.removeAdjustment(teacherId(), adjustmentId);
    }

    /** GET /api/v1/teacher/bank-accounts — teacher only; bank accounts used for VietQR. */
    @GetMapping("/bank-accounts")
    public List<BankAccountResponse> bankAccounts() {
        return tuitionService.bankAccounts(teacherId());
    }

    /** POST /api/v1/teacher/bank-accounts — teacher only; adds a bank account (the first one becomes default). */
    @PostMapping("/bank-accounts")
    public BankAccountResponse addBankAccount(@Valid @RequestBody BankAccountRequest request) {
        return tuitionService.addBankAccount(teacherId(), request);
    }

    /**
     * POST /api/v1/teacher/bank-accounts/{accountId}/default — teacher only; makes the account the default for VietQR.
     */
    @PostMapping("/bank-accounts/{accountId}/default")
    public void setDefault(@PathVariable Long accountId) {
        tuitionService.setDefaultBankAccount(teacherId(), accountId);
    }

    /** DELETE /api/v1/teacher/bank-accounts/{accountId} — teacher only; removes a bank account. */
    @DeleteMapping("/bank-accounts/{accountId}")
    public void removeBankAccount(@PathVariable Long accountId) {
        tuitionService.removeBankAccount(teacherId(), accountId);
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
