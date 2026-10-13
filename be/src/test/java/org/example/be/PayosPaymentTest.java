package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentRequestResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.entity.finance.FeeModel;
import org.example.be.repository.payment.PayosCheckoutRepository;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.payment.PayosException;
import org.example.be.service.payment.PayosGateway;
import org.example.be.service.payment.PayosGateway.CreateLinkCommand;
import org.example.be.service.payment.PayosGateway.Credentials;
import org.example.be.service.payment.PayosGateway.LinkInfo;
import org.example.be.service.payment.PayosSignature;
import org.example.be.service.subscription.SubscriptionBillingService;
import org.example.be.service.subscription.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.example.be.support.IntegrationTest;
import jakarta.persistence.EntityManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PayOS integration: teacher account connection, payment links (student, public page, plan), signed webhooks,
 * idempotent counting between webhook and reconciliation, tenant isolation. The PayOS gateway is mocked.
 */
class PayosPaymentTest extends IntegrationTest {

    private static final JsonMapper JSON = JsonMapper.shared();
    private static final String SYSTEM_KEY = "test-checksum-key";
    private static final String KEY_A = "checksum-key-of-teacher-A";
    private static final String KEY_B = "checksum-key-of-teacher-B";

    @MockitoBean
    private PayosGateway gateway;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private SubscriptionBillingService billingService;
    @Autowired
    private SubscriptionService subscriptionService;
    @Autowired
    private PayosCheckoutRepository checkoutRepository;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private EntityManager entityManager;

    private Long teacherA;
    private Long teacherB;
    private String tokenA;
    private String tokenB;
    private Long studentUserId;
    private String tokenStudent;
    private InvoiceResponse invoice;
    private long remaining;

    /** Teacher A has an issued monthly invoice for a student account; teacher B is the attacker. */
    @BeforeEach
    void setUp() {
        teacherA = createTeacher("Giáo viên A");
        teacherB = createTeacher("Giáo viên B");
        tokenA = bearer(teacherA, UserRole.TEACHER);
        tokenB = bearer(teacherB, UserRole.TEACHER);
        LocalDate first = LocalDate.now().withDayOfMonth(1);
        ClassDetailResponse classroom = createClass(teacherA, "Toán A", FeeModel.MONTHLY, 500_000, first);
        Long[] student = createStudentAccount("Học viên PayOS");
        studentUserId = student[0];
        tokenStudent = bearer(studentUserId, UserRole.STUDENT);
        enrollAccount(teacherA, student[1], classroom.id(), first);
        InvoiceResponse draft = invoiceService.generate(teacherA, new GenerateInvoicesRequest(classroom.id(), first,
                first.plusMonths(1).minusDays(1))).invoices().getFirst();
        invoice = invoiceService.issue(teacherA, draft.id());
        remaining = invoice.remainingAmount();
        assertThat(remaining).isGreaterThan(0);
        when(gateway.createPaymentLink(any(), any())).thenAnswer(call -> {
            CreateLinkCommand command = call.getArgument(1);
            return new PayosGateway.CreatedLink("plink-" + command.orderCode(), "https://pay.payos.vn/web/" + command.orderCode());
        });
    }

    // ----- connection of the teacher's PayOS account -----

    /** Connecting stores encrypted keys, confirms the webhook and never echoes the full keys. */
    @Test
    void teacherConnectsPayosWithEncryptedKeysAndMaskedResponse() throws Exception {
        String body = mockMvc.perform(put("/api/v1/teacher/payos").header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content(keys(KEY_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.webhookConfirmed").value(true))
                .andExpect(jsonPath("$.apiKeyLast4").value("5678"))
                .andExpect(jsonPath("$.checksumKeyLast4").value(KEY_A.substring(KEY_A.length() - 4)))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("tc-api-key-5678").doesNotContain(KEY_A).doesNotContain("tc-client-1234");
        flush();
        String stored = jdbc.sql("select client_id_encrypted || api_key_encrypted || checksum_key_encrypted from payment.teacher_payos_accounts where teacher_id = ?")
                .param(teacherA).query(String.class).single();
        assertThat(stored).doesNotContain("tc-client-1234").doesNotContain("tc-api-key-5678").doesNotContain(KEY_A);
        ArgumentCaptor<Credentials> credentials = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway).confirmWebhook(credentials.capture(), contains("/api/v1/public/payos/webhooks/teachers/"));
        assertThat(credentials.getValue().checksumKey()).isEqualTo(KEY_A);
    }

    /** A failed webhook confirmation keeps the keys but PayOS stays off for students. */
    @Test
    void failedWebhookConfirmationKeepsKeysButDisablesPayosForStudents() throws Exception {
        doThrow(new PayosException("20", "Webhook url invalid")).when(gateway).confirmWebhook(any(), anyString());
        mockMvc.perform(put("/api/v1/teacher/payos").header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content(keys(KEY_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.webhookConfirmed").value(false))
                .andExpect(jsonPath("$.lastError").isNotEmpty());
        mockMvc.perform(get("/api/v1/student/invoices").header("Authorization", tokenStudent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].payosEnabled").value(false));
    }

    /** Teacher B does not see teacher A's PayOS connection. */
    @Test
    void otherTeacherDoesNotSeeConnection() throws Exception {
        connect(tokenA, KEY_A);
        mockMvc.perform(get("/api/v1/teacher/payos").header("Authorization", tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(false));
    }

    /** Disconnecting removes the account, disables PayOS and makes the old webhook URL 404. */
    @Test
    void disconnectRemovesAccountAndOldWebhookUrl() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        mockMvc.perform(delete("/api/v1/teacher/payos").header("Authorization", tokenA)).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/teacher/payos").header("Authorization", tokenA))
                .andExpect(jsonPath("$.connected").value(false));
        mockMvc.perform(get("/api/v1/student/invoices").header("Authorization", tokenStudent))
                .andExpect(jsonPath("$[0].payosEnabled").value(false));
        postWebhook(webhookToken, webhook(1L, 1000, "REF", "00", KEY_A)).andExpect(status().isNotFound());
    }

    // ----- payment links -----

    /** The student gets a PayOS link for the exact amount, a short description and the result-page URL; reused on repeat. */
    @Test
    void studentCheckoutCreatesAndReusesLink() throws Exception {
        connect(tokenA, KEY_A);
        JsonNode first = studentCheckout();
        assertThat(first.path("checkoutUrl").asString()).startsWith("https://pay.payos.vn/");
        ArgumentCaptor<Credentials> credentials = ArgumentCaptor.forClass(Credentials.class);
        ArgumentCaptor<CreateLinkCommand> command = ArgumentCaptor.forClass(CreateLinkCommand.class);
        verify(gateway).createPaymentLink(credentials.capture(), command.capture());
        assertThat(credentials.getValue().clientId()).isEqualTo("tc-client-1234");
        assertThat(command.getValue().amount()).isEqualTo(InvoiceService.checkoutAmount(invoice));
        assertThat(command.getValue().description()).hasSizeLessThanOrEqualTo(9).matches("[A-Za-z0-9]+");
        assertThat(command.getValue().returnUrl()).contains("/payment/result?ref=" + first.path("ref").asString());
        JsonNode second = studentCheckout();
        assertThat(second.path("ref").asString()).isEqualTo(first.path("ref").asString());
        verify(gateway, times(1)).createPaymentLink(any(), any());
    }

    /** Another student gets 404 for a checkout of someone else's invoice. */
    @Test
    void otherStudentGets404ForCheckout() throws Exception {
        connect(tokenA, KEY_A);
        String other = bearer(createStudentAccount("Bạn khác")[0], UserRole.STUDENT);
        mockMvc.perform(post("/api/v1/student/invoices/{id}/payos-checkout", invoice.id()).header("Authorization", other))
                .andExpect(status().isNotFound());
    }

    /** Checkout is refused (400) while the teacher has not connected PayOS. */
    @Test
    void checkoutWithoutTeacherPayosIs400() throws Exception {
        mockMvc.perform(post("/api/v1/student/invoices/{id}/payos-checkout", invoice.id()).header("Authorization", tokenStudent))
                .andExpect(status().isBadRequest());
    }

    /** Any PayOS error code (even 231) is a 400 without retry and leaves no checkout row behind. */
    @Test
    void payosCreateLinkErrorIs400WithoutRetry() throws Exception {
        connect(tokenA, KEY_A);
        doThrow(new PayosException("231", "Đơn hàng đã tồn tại")).when(gateway).createPaymentLink(any(), any());
        mockMvc.perform(post("/api/v1/student/invoices/{id}/payos-checkout", invoice.id()).header("Authorization", tokenStudent))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Không tạo được link PayOS")));
        verify(gateway, times(1)).createPaymentLink(any(), any());
        flush();
        assertThat(count("select count(*) from payment.payos_checkouts where invoice_id = ?", invoice.id())).isZero();
    }

    /** The teacher gets a stable public payment URL; the public invoice hides internal ids and can start a checkout. */
    @Test
    void publicPaymentLinkWorksWithoutInternalIds() throws Exception {
        connect(tokenA, KEY_A);
        String url = paymentLink();
        assertThat(url).contains("/pay/");
        assertThat(paymentLink()).isEqualTo(url);
        String token = url.substring(url.lastIndexOf('/') + 1);
        mockMvc.perform(get("/api/v1/public/invoice-payments/{t}", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invoiceNumber").value(invoice.invoiceNumber()))
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.studentId").doesNotExist())
                .andExpect(jsonPath("$.teacherId").doesNotExist());
        mockMvc.perform(post("/api/v1/public/invoice-payments/{t}/payos-checkout", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkoutUrl").isNotEmpty());
    }

    /** Teacher B cannot create a payment link for teacher A's invoice. */
    @Test
    void otherTeacherCannotCreatePaymentLink() throws Exception {
        connect(tokenA, KEY_A);
        connect(tokenB, KEY_B);
        mockMvc.perform(post("/api/v1/teacher/invoices/{id}/payment-link", invoice.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
    }

    /** A voided invoice's public payment page is gone (404). */
    @Test
    void voidedInvoicePublicPageIs404() throws Exception {
        connect(tokenA, KEY_A);
        String url = paymentLink();
        String token = url.substring(url.lastIndexOf('/') + 1);
        mockMvc.perform(post("/api/v1/teacher/invoices/{id}/void", invoice.id()).header("Authorization", tokenA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Nhập nhầm\"}")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/public/invoice-payments/{t}", token)).andExpect(status().isNotFound());
    }

    /** PAYOS cannot be recorded by hand. */
    @Test
    void manualPayosPaymentIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/teacher/invoices/{id}/payments", invoice.id()).header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1000,\"paymentMethod\":\"PAYOS\"}"))
                .andExpect(status().isBadRequest());
    }

    // ----- webhooks: tuition -----

    /** A correctly signed full-amount webhook pays the invoice once, issues a receipt, notifies and audits. */
    @Test
    void signedWebhookPaysInvoiceAndIsIdempotent() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        long orderCode = createStudentCheckout();
        String body = webhook(orderCode, remaining, "TF230204212323", "00", KEY_A);

        postWebhook(webhookToken, body).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        flush();
        assertThat(invoiceStatus()).isEqualTo("PAID");
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS' and voided_at is null and transaction_reference = 'TF230204212323'", invoice.id())).isEqualTo(1);
        assertThat(count("select count(*) from finance.payment_receipts r join finance.tuition_payments p on p.id = r.payment_id where p.invoice_id = ?", invoice.id())).isEqualTo(1);
        assertThat(checkoutText(orderCode, "checkout_status")).isEqualTo("PAID");
        assertThat(checkoutLong(orderCode, "webhook_amount_total")).isEqualTo(remaining);
        assertThat(checkoutLong(orderCode, "amount_received")).isEqualTo(remaining);
        assertThat(jdbc.sql("select outcome || ':' || applied_amount from payment.payos_transactions t join payment.payos_checkouts c on c.id = t.checkout_id where c.order_code = ?")
                .param(orderCode).query(String.class).single()).isEqualTo("APPLIED:" + remaining);
        assertThat(count("select count(*) from notification.in_app_notifications where recipient_user_id = ? and notification_type = 'PAYOS_PAYMENT_RECEIVED'", teacherA)).isEqualTo(1);
        assertThat(count("select count(*) from notification.in_app_notifications where recipient_user_id = ? and notification_type = 'PAYMENT_RECEIVED'", studentUserId)).isEqualTo(1);
        assertThat(count("select count(*) from administration.audit_logs where teacher_id = ? and action_name = 'PAYOS_PAYMENT_RECORDED'", teacherA)).isEqualTo(1);

        postWebhook(webhookToken, body).andExpect(status().isOk());
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(1);
        assertThat(count("select count(*) from payment.payos_transactions t join payment.payos_checkouts c on c.id = t.checkout_id where c.order_code = ?", orderCode)).isEqualTo(1);
    }

    /** Changing the amount after signing is rejected with 400 and records nothing. */
    @Test
    void tamperedWebhookIsRejected() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        long orderCode = createStudentCheckout();
        String body = webhook(orderCode, remaining, "TF1", "00", KEY_A).replace("\"amount\":" + remaining, "\"amount\":" + (remaining + 1));
        postWebhook(webhookToken, body).andExpect(status().isBadRequest());
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isZero();
    }

    /** Teacher B's own token and key cannot be used against teacher A's order (silently ignored). */
    @Test
    void otherTeacherWebhookForForeignOrderIsNoOp() throws Exception {
        connect(tokenA, KEY_A);
        String tokenOfB = connect(tokenB, KEY_B);
        long orderCode = createStudentCheckout();
        postWebhook(tokenOfB, webhook(orderCode, remaining, "TF2", "00", KEY_B)).andExpect(status().isOk());
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isZero();
    }

    /** A webhook sent to A's URL but signed with another key is rejected. */
    @Test
    void webhookSignedWithWrongKeyIsRejected() throws Exception {
        String tokenOfA = connect(tokenA, KEY_A);
        connect(tokenB, KEY_B);
        long orderCode = createStudentCheckout();
        postWebhook(tokenOfA, webhook(orderCode, remaining, "TF3", "00", KEY_B)).andExpect(status().isBadRequest());
    }

    /** Two partial transfers with different references add up to a paid invoice, each counted once. */
    @Test
    void twoPartialTransfersPayTheInvoice() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        long orderCode = createStudentCheckout();
        long part = remaining * 4 / 10;
        postWebhook(webhookToken, webhook(orderCode, part, "R1", "00", KEY_A)).andExpect(status().isOk());
        flush();
        assertThat(invoiceStatus()).isEqualTo("PARTIALLY_PAID");
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(1);

        postWebhook(webhookToken, webhook(orderCode, remaining - part, "R2", "00", KEY_A)).andExpect(status().isOk());
        flush();
        assertThat(invoiceStatus()).isEqualTo("PAID");
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(2);
        assertThat(count("select coalesce(sum(amount), 0) from finance.tuition_payments where invoice_id = ? and voided_at is null", invoice.id())).isEqualTo(remaining);
        assertThat(checkoutLong(orderCode, "webhook_amount_total")).isEqualTo(remaining);
        assertThat(count("select coalesce(sum(applied_amount), 0) from payment.payos_transactions t join payment.payos_checkouts c on c.id = t.checkout_id where c.order_code = ?", orderCode)).isEqualTo(remaining);
    }

    /** Reconciliation of an already-webhooked partial amount counts nothing; only the later difference is recorded. */
    @Test
    void reconciliationAfterPartialWebhookRecordsOnlyTheDifference() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        JsonNode checkout = studentCheckout();
        String ref = checkout.path("ref").asString();
        long orderCode = orderCodeOf(ref);
        long part = remaining * 4 / 10;
        postWebhook(webhookToken, webhook(orderCode, part, "R1", "00", KEY_A)).andExpect(status().isOk());

        when(gateway.getPaymentLink(any(), eq(orderCode))).thenReturn(new LinkInfo("UNDERPAID", remaining, part));
        mockMvc.perform(get("/api/v1/public/payos/checkouts/{ref}", ref)).andExpect(status().isOk());
        flush();
        assertThat(jdbc.sql("select outcome from payment.payos_transactions where reference = ?").param("SYNC:" + part)
                .query(String.class).single()).isEqualTo("ALREADY_COUNTED");
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(1);

        ageSync(orderCode);
        when(gateway.getPaymentLink(any(), eq(orderCode))).thenReturn(new LinkInfo("PAID", remaining, remaining));
        mockMvc.perform(get("/api/v1/public/payos/checkouts/{ref}", ref)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));
        flush();
        assertThat(invoiceStatus()).isEqualTo("PAID");
        assertThat(count("select coalesce(sum(amount), 0) from finance.tuition_payments where invoice_id = ? and voided_at is null", invoice.id())).isEqualTo(remaining);
        assertThat(count("select applied_amount from payment.payos_transactions where reference = ?", "SYNC:" + remaining)).isEqualTo(remaining - part);
    }

    /** Money already recorded through the status page is not recorded again by a webhook for the same transfer. */
    @Test
    void webhookAfterReconciliationDoesNotDoubleCount() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        String ref = studentCheckout().path("ref").asString();
        long orderCode = orderCodeOf(ref);
        when(gateway.getPaymentLink(any(), eq(orderCode))).thenReturn(new LinkInfo("PAID", remaining, remaining));
        mockMvc.perform(get("/api/v1/public/payos/checkouts/{ref}", ref)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(1);
        assertThat(jdbc.sql("select outcome from payment.payos_transactions where reference = ?").param("SYNC:" + remaining)
                .query(String.class).single()).isEqualTo("APPLIED");

        postWebhook(webhookToken, webhook(orderCode, remaining, "ANY-REF", "00", KEY_A)).andExpect(status().isOk());
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(1);
        assertThat(jdbc.sql("select outcome || ':' || applied_amount from payment.payos_transactions where reference = 'ANY-REF'")
                .query(String.class).single()).isEqualTo("ALREADY_COUNTED:0");
    }

    /** A webhook arriving first and a later status-page check do not double count either. */
    @Test
    void reconciliationAfterFullWebhookDoesNotDoubleCount() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        String ref = studentCheckout().path("ref").asString();
        long orderCode = orderCodeOf(ref);
        postWebhook(webhookToken, webhook(orderCode, remaining, "FULL", "00", KEY_A)).andExpect(status().isOk());
        ageSync(orderCode);
        when(gateway.getPaymentLink(any(), eq(orderCode))).thenReturn(new LinkInfo("PAID", remaining, remaining));
        mockMvc.perform(get("/api/v1/public/payos/checkouts/{ref}", ref)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(1);
        assertThat(count("select coalesce(sum(applied_amount), 0) from payment.payos_transactions t join payment.payos_checkouts c on c.id = t.checkout_id where c.order_code = ?", orderCode)).isEqualTo(remaining);
    }

    /** Money arriving for an invoice the teacher already settled by hand is flagged for review, not recorded. */
    @Test
    void moneyForAlreadyPaidInvoiceNeedsReview() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        long orderCode = createStudentCheckout();
        mockMvc.perform(post("/api/v1/teacher/invoices/{id}/payments", invoice.id()).header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":" + remaining + ",\"paymentMethod\":\"CASH\"}"))
                .andExpect(status().isOk());
        postWebhook(webhookToken, webhook(orderCode, remaining, "LATE", "00", KEY_A)).andExpect(status().isOk());
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isZero();
        assertThat(checkoutText(orderCode, "checkout_status")).isEqualTo("NEEDS_REVIEW");
        assertThat(jdbc.sql("select outcome from payment.payos_transactions where reference = 'LATE'").query(String.class).single())
                .isEqualTo("NEEDS_REVIEW");
        assertThat(count("select count(*) from notification.in_app_notifications where recipient_user_id = ? and notification_type = 'PAYOS_PAYMENT_REVIEW'", teacherA)).isEqualTo(1);
        mockMvc.perform(get("/api/v1/teacher/payos").header("Authorization", tokenA))
                .andExpect(jsonPath("$.issues.length()").value(1));
    }

    /** Failure codes in the signed data (or a missing code) are ignored with 200. */
    @Test
    void webhookWithoutSuccessCodeIsIgnored() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        long orderCode = createStudentCheckout();
        postWebhook(webhookToken, webhook(orderCode, remaining, "F1", "01", KEY_A)).andExpect(status().isOk());
        postWebhook(webhookToken, webhook(orderCode, remaining, "F2", null, KEY_A)).andExpect(status().isOk());
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isZero();
        assertThat(count("select count(*) from payment.payos_transactions t join payment.payos_checkouts c on c.id = t.checkout_id where c.order_code = ?", orderCode)).isZero();
    }

    /** PayOS's confirm-webhook test payload (unknown order) gets 200; an unknown teacher token gets 404. */
    @Test
    void unknownOrderIsAcceptedAndUnknownTokenIs404() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        postWebhook(webhookToken, webhook(123L, 3000, "TF230204212323", "00", KEY_A))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        mockMvc.perform(post("/api/v1/public/payos/webhooks/system").contentType(MediaType.APPLICATION_JSON)
                        .content(webhook(123L, 3000, "TF230204212323", "00", SYSTEM_KEY)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        postWebhook("no-such-token-" + "x".repeat(30), webhook(123L, 3000, "TF", "00", KEY_A)).andExpect(status().isNotFound());
    }

    // ----- result page -----

    /** The status page ignores query parameters and only trusts PayOS; an unknown ref is 404. */
    @Test
    void statusPageDoesNotTrustQueryAndUnknownRefIs404() throws Exception {
        connect(tokenA, KEY_A);
        String ref = studentCheckout().path("ref").asString();
        long orderCode = orderCodeOf(ref);
        when(gateway.getPaymentLink(any(), eq(orderCode))).thenReturn(new LinkInfo("PENDING", remaining, 0));
        mockMvc.perform(get("/api/v1/public/payos/checkouts/{ref}?status=PAID&code=00&cancel=false", ref))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.amountReceived").value(0));
        flush();
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isZero();
        mockMvc.perform(get("/api/v1/public/payos/checkouts/{ref}", "unknown-ref")).andExpect(status().isNotFound());
    }

    // ----- plan payments -----

    /** The teacher gets a system-account link for a pending plan request; another teacher gets 404. */
    @Test
    void planCheckoutUsesSystemAccountAndIsolatedPerTeacher() throws Exception {
        PaymentRequestResponse request = planRequest(teacherA);
        mockMvc.perform(post("/api/v1/teacher/billing/requests/{id}/payos-checkout", request.id()).header("Authorization", tokenA))
                .andExpect(status().isOk()).andExpect(jsonPath("$.checkoutUrl").isNotEmpty());
        ArgumentCaptor<Credentials> credentials = ArgumentCaptor.forClass(Credentials.class);
        ArgumentCaptor<CreateLinkCommand> command = ArgumentCaptor.forClass(CreateLinkCommand.class);
        verify(gateway).createPaymentLink(credentials.capture(), command.capture());
        assertThat(credentials.getValue().clientId()).isEqualTo("test-client");
        assertThat(command.getValue().description()).isEqualTo(request.transferReference());
        assertThat(command.getValue().amount()).isEqualTo(request.amount());
        mockMvc.perform(post("/api/v1/teacher/billing/requests/{id}/payos-checkout", request.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
    }

    /** A full system webhook activates the plan exactly once and marks the payment as gateway-confirmed. */
    @Test
    void systemWebhookActivatesPlanOnce() throws Exception {
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id());
        String body = webhook(orderCode, request.amount(), "PLANREF", "00", SYSTEM_KEY);
        postSystem(body).andExpect(status().isOk());
        flush();
        assertThat(jdbc.sql("select payment_status || ':' || payment_method || ':' || coalesce(reviewed_by_user_id::text, 'none') from subscription.subscription_payments where id = ?")
                .param(request.id()).query(String.class).single()).isEqualTo("CONFIRMED:PAYMENT_GATEWAY:none");
        assertThat(subscriptionService.teacherPlan(teacherA).planCode()).isEqualTo("STUDIO");
        assertThat(count("select count(*) from notification.in_app_notifications where recipient_user_id = ? and notification_type = 'SUBSCRIPTION_ACTIVATED'", teacherA)).isEqualTo(1);
        Instant end = periodEnd();

        postSystem(body).andExpect(status().isOk());
        postSystem(webhook(orderCode, request.amount(), "OTHERREF", "00", SYSTEM_KEY)).andExpect(status().isOk());
        flush();
        assertThat(periodEnd()).isEqualTo(end);
    }

    /** A plan order signed with a teacher's key is rejected; a plan order sent to a teacher URL is ignored. */
    @Test
    void planOrderCannotBeForgedThroughTeacherKeyOrUrl() throws Exception {
        String webhookToken = connect(tokenA, KEY_A);
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id());
        postSystem(webhook(orderCode, request.amount(), "FORGED", "00", KEY_A)).andExpect(status().isBadRequest());
        postWebhook(webhookToken, webhook(orderCode, request.amount(), "FORGED2", "00", KEY_A)).andExpect(status().isOk());
        flush();
        assertThat(paymentStatus(request.id())).isEqualTo("PENDING");
    }

    /** Less money than the plan price keeps the request pending and leaves a note for the admin. */
    @Test
    void underpaidPlanStaysPendingWithNote() throws Exception {
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id());
        postSystem(webhook(orderCode, request.amount() - 1000, "SHORT", "00", SYSTEM_KEY)).andExpect(status().isOk());
        flush();
        assertThat(paymentStatus(request.id())).isEqualTo("PENDING");
        assertThat(jdbc.sql("select admin_note from subscription.subscription_payments where id = ?").param(request.id())
                .query(String.class).single()).contains("PayOS");
        assertThat(checkoutText(orderCode, "checkout_status")).isEqualTo("NEEDS_REVIEW");
    }

    /** Cancelling the request still succeeds when PayOS refuses to cancel the open link. */
    @Test
    void cancellingPlanRequestSurvivesPayosCancelFailure() throws Exception {
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id());
        doThrow(new PayosException("HTTP_500", "boom")).when(gateway).cancelPaymentLink(any(), anyLong(), anyString());
        mockMvc.perform(delete("/api/v1/teacher/billing/requests/{id}", request.id()).header("Authorization", tokenA))
                .andExpect(status().isOk());
        flush();
        assertThat(checkoutText(orderCode, "checkout_status")).isEqualTo("CANCELLED");
        verify(gateway).cancelPaymentLink(any(), eq(orderCode), anyString());
    }

    /** Billing exposes payosEnabled and the payment method of each request. */
    @Test
    void billingExposesPayosFlagAndPaymentMethod() throws Exception {
        planRequest(teacherA);
        mockMvc.perform(get("/api/v1/teacher/billing").header("Authorization", tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payosEnabled").value(true))
                .andExpect(jsonPath("$.payments[0].paymentMethod").isNotEmpty());
    }

    // ----- admin -----

    /** Only the admin can verify the system webhook. */
    @Test
    void onlyAdminConfirmsSystemWebhook() throws Exception {
        mockMvc.perform(post("/api/v1/admin/payos/confirm-webhook").header("Authorization", tokenA))
                .andExpect(status().isForbidden());
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        mockMvc.perform(post("/api/v1/admin/payos/confirm-webhook").header("Authorization", bearer(adminId, UserRole.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmed").value(true))
                .andExpect(jsonPath("$.webhookUrl").value(containsString("/api/v1/public/payos/webhooks/system")));
    }

    // ----- review fixes -----

    /** Switching to another PayOS client id cancels the open tuition links of the old channel (cancel with old keys). */
    @Test
    void changingClientIdCancelsOpenLinksOfOldAccount() throws Exception {
        connect(tokenA, KEY_A);
        long orderCode = createStudentCheckout();
        mockMvc.perform(put("/api/v1/teacher/payos").header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"other-client-9999\",\"apiKey\":\"other-api-key\",\"checksumKey\":\"" + KEY_B + "\"}"))
                .andExpect(status().isOk());
        assertThat(checkoutText(orderCode, "checkout_status")).isEqualTo("CANCELLED");
        ArgumentCaptor<Credentials> credentials = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway).cancelPaymentLink(credentials.capture(), eq(orderCode), anyString());
        assertThat(credentials.getValue().clientId()).isEqualTo("tc-client-1234");
    }

    /** Re-saving the same client id keeps open links. */
    @Test
    void resavingSameClientIdKeepsOpenLinks() throws Exception {
        connect(tokenA, KEY_A);
        long orderCode = createStudentCheckout();
        connect(tokenA, KEY_A);
        assertThat(checkoutText(orderCode, "checkout_status")).isEqualTo("PENDING");
    }

    /** A link cancelled locally (PayOS cancel failed) but paid anyway is still recorded through the status page. */
    @Test
    void reconciliationRecordsMoneyOnLocallyCancelledLink() throws Exception {
        connect(tokenA, KEY_A);
        String ref = studentCheckout().path("ref").asString();
        long orderCode = orderCodeOf(ref);
        jdbc.sql("update payment.payos_checkouts set checkout_status = 'CANCELLED' where order_code = ?").param(orderCode).update();
        entityManager.clear();
        when(gateway.getPaymentLink(any(), eq(orderCode))).thenReturn(new LinkInfo("PAID", remaining, remaining));
        mockMvc.perform(get("/api/v1/public/payos/checkouts/{ref}", ref)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"));
        assertThat(invoiceStatus()).isEqualTo("PAID");
        assertThat(count("select count(*) from finance.tuition_payments where invoice_id = ? and payment_method = 'PAYOS'", invoice.id())).isEqualTo(1);
    }

    /** Underpaid plan notes are appended to the admin note instead of overwriting it. */
    @Test
    void planGatewayNotesAreAppended() {
        PaymentRequestResponse request = planRequest(teacherA);
        jdbc.sql("update subscription.subscription_payments set admin_note = 'Ghi chú cũ' where id = ?").param(request.id()).update();
        billingService.noteGatewayIssue(request.id(), "PayOS: đã nhận 1/2");
        assertThat(jdbc.sql("select admin_note from subscription.subscription_payments where id = ?").param(request.id())
                .query(String.class).single()).isEqualTo("Ghi chú cũ · PayOS: đã nhận 1/2");
    }

    // ----- helpers -----

    /** Matcher shortcut: a String argument containing the text. */
    private static String contains(String text) {
        return org.mockito.ArgumentMatchers.contains(text);
    }

    /** Request body with the teacher's PayOS keys. */
    private static String keys(String checksumKey) {
        return "{\"clientId\":\"tc-client-1234\",\"apiKey\":\"tc-api-key-5678\",\"checksumKey\":\"" + checksumKey + "\"}";
    }

    /** Connects PayOS for the caller (webhook confirmation succeeds) and returns the webhook token of the URL. */
    private String connect(String authorization, String checksumKey) throws Exception {
        String body = mockMvc.perform(put("/api/v1/teacher/payos").header("Authorization", authorization)
                        .contentType(MediaType.APPLICATION_JSON).content(keys(checksumKey)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String url = JSON.readTree(body).path("webhookUrl").asString();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    /** Student starts a PayOS checkout for the invoice. */
    private JsonNode studentCheckout() throws Exception {
        String body = mockMvc.perform(post("/api/v1/student/invoices/{id}/payos-checkout", invoice.id())
                        .header("Authorization", tokenStudent))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(body);
    }

    /** Student checkout and its order code. */
    private long createStudentCheckout() throws Exception {
        return orderCodeOf(studentCheckout().path("ref").asString());
    }

    /** Teacher A asks for the public payment link of the invoice. */
    private String paymentLink() throws Exception {
        String body = mockMvc.perform(post("/api/v1/teacher/invoices/{id}/payment-link", invoice.id()).header("Authorization", tokenA))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JSON.readTree(body).path("url").asString();
    }

    /** Order code of the checkout with the given public ref. */
    private long orderCodeOf(String ref) {
        flush();
        return jdbc.sql("select order_code from payment.payos_checkouts where public_token = ?").param(ref).query(Long.class).single();
    }

    /** Sets up the plan price and a pending STUDIO monthly request of the teacher. */
    private PaymentRequestResponse planRequest(Long teacher) {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        long prices = jdbc.sql("select count(*) from subscription.subscription_plan_prices p join subscription.subscription_plans s on s.id = p.plan_id where s.plan_code = 'STUDIO' and p.billing_cycle = 'MONTHLY'")
                .query(Long.class).single();
        if (prices == 0) {
            subscriptionService.addPrice(adminId, "STUDIO", new PlanPriceRequest("MONTHLY", 399_000L, null));
        }
        return billingService.requestPlan(teacher, "STUDIO", "MONTHLY");
    }

    /** Teacher A opens a PayOS checkout for the plan request; returns the order code. */
    private long planCheckout(Long paymentId) throws Exception {
        String body = mockMvc.perform(post("/api/v1/teacher/billing/requests/{id}/payos-checkout", paymentId).header("Authorization", tokenA))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return orderCodeOf(JSON.readTree(body).path("ref").asString());
    }

    /** Builds a webhook body signed with the key; dataCode null omits data.code. */
    private static String webhook(long orderCode, long amount, String reference, String dataCode, String key) {
        ObjectNode data = JSON.createObjectNode();
        data.put("orderCode", orderCode);
        data.put("amount", amount);
        data.put("description", "HP260001");
        data.put("accountNumber", "12345678");
        data.put("reference", reference);
        data.put("transactionDateTime", "2026-10-12 10:15:00");
        data.put("currency", "VND");
        data.put("paymentLinkId", "plink-" + orderCode);
        if (dataCode != null) {
            data.put("code", dataCode);
        }
        data.put("desc", "Thành công");
        data.put("counterAccountName", "");
        data.putNull("counterAccountNumber");
        ObjectNode root = JSON.createObjectNode();
        root.put("code", "00");
        root.put("desc", "success");
        root.put("success", true);
        root.set("data", data);
        root.put("signature", PayosSignature.signData(data, key));
        return JSON.writeValueAsString(root);
    }

    /** POSTs a webhook to a teacher URL. */
    private ResultActions postWebhook(String webhookToken, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/public/payos/webhooks/teachers/{t}", webhookToken)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** POSTs a webhook to the system URL. */
    private ResultActions postSystem(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/public/payos/webhooks/system").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Pretends the last reconciliation was a minute ago so the status page asks PayOS again. */
    private void ageSync(long orderCode) {
        var checkout = checkoutRepository.findWithLockByOrderCode(orderCode).orElseThrow();
        checkout.setLastSyncedAt(Instant.now().minusSeconds(60));
        checkoutRepository.saveAndFlush(checkout);
    }

    /** Writes pending JPA changes so JdbcClient sees them. */
    private void flush() {
        entityManager.flush();
    }

    /** Single-number query. */
    private long count(String sql, Object... params) {
        flush();
        return jdbc.sql(sql).params(params).query(Long.class).single();
    }

    /** invoice_status of the test invoice. */
    private String invoiceStatus() {
        flush();
        return jdbc.sql("select invoice_status from finance.tuition_invoices where id = ?").param(invoice.id()).query(String.class).single();
    }

    /** A text column of a checkout. */
    private String checkoutText(long orderCode, String column) {
        flush();
        return jdbc.sql("select " + column + " from payment.payos_checkouts where order_code = ?").param(orderCode).query(String.class).single();
    }

    /** A numeric column of a checkout. */
    private long checkoutLong(long orderCode, String column) {
        flush();
        return jdbc.sql("select " + column + " from payment.payos_checkouts where order_code = ?").param(orderCode).query(Long.class).single();
    }

    /** payment_status of a subscription payment. */
    private String paymentStatus(Long paymentId) {
        flush();
        return jdbc.sql("select payment_status from subscription.subscription_payments where id = ?").param(paymentId).query(String.class).single();
    }

    /** current_period_end of teacher A's subscription. */
    private Instant periodEnd() {
        flush();
        return jdbc.sql("select current_period_end from subscription.teacher_subscriptions where teacher_id = ? order by id desc limit 1")
                .param(teacherA).query(java.sql.Timestamp.class).single().toInstant();
    }
}
