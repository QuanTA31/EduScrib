package org.example.be;

import jakarta.persistence.EntityManager;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentRequestResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.service.administration.DataRetentionService;
import org.example.be.service.payment.PayosException;
import org.example.be.service.payment.PayosGateway;
import org.example.be.service.payment.PayosGateway.CreateLinkCommand;
import org.example.be.service.payment.PayosGateway.Credentials;
import org.example.be.service.payment.PayosSignature;
import org.example.be.service.subscription.SubscriptionBillingService;
import org.example.be.service.subscription.SubscriptionService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Admin payment settings: system PayOS account (DB over env, verified before saving, per-checkout keys, password
 * re-entry, key retention) and the plan-payment bank account. The PayOS gateway is mocked.
 * Case 23 (billing env precedence via a separate property source) is skipped: it needs a new Spring context.
 */
class SystemPaymentSettingsTest extends IntegrationTest {

    private static final JsonMapper JSON = JsonMapper.shared();
    private static final String PASSWORD = "Admin@12345";
    private static final String ENV_KEY = "test-checksum-key";
    private static final String CLIENT = "sys-client-7777";
    private static final String API = "sys-api-key-8888";
    private static final String CHECKSUM = "sys-checksum-9999";
    private static final String BASE = "/api/v1/admin/payos/system-account";

    @MockitoBean
    private PayosGateway gateway;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private SubscriptionBillingService billingService;
    @Autowired
    private SubscriptionService subscriptionService;
    @Autowired
    private DataRetentionService retentionService;

    private Long adminId;
    private String admin;
    private Long teacherA;
    private String tokenA;

    /** Admin and a teacher with a mocked PayOS gateway that creates links. */
    @BeforeEach
    void setUp() {
        adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        admin = bearer(adminId, UserRole.ADMIN);
        teacherA = createTeacher("Giáo viên A");
        tokenA = bearer(teacherA, UserRole.TEACHER);
        when(gateway.createPaymentLink(any(), any())).thenAnswer(call -> {
            CreateLinkCommand command = call.getArgument(1);
            return new PayosGateway.CreatedLink("plink-" + command.orderCode(), "https://pay.payos.vn/web/" + command.orderCode());
        });
    }

    // ----- access -----

    /** Teachers and students are refused on every admin payment-settings endpoint. */
    @Test
    void nonAdminsAreForbidden() throws Exception {
        String student = bearer(createStudentAccount("HV")[0], UserRole.STUDENT);
        for (String token : new String[]{tokenA, student}) {
            mockMvc.perform(get(BASE).header("Authorization", token)).andExpect(status().isForbidden());
            mockMvc.perform(put(BASE).header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(connectBody(PASSWORD)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post(BASE + "/disconnect").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                    .content(pw(PASSWORD))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/admin/billing-account").header("Authorization", token)).andExpect(status().isForbidden());
            mockMvc.perform(put("/api/v1/admin/billing-account").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content(bankBody(PASSWORD))).andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/admin/billing-account/reset").header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON).content(pw(PASSWORD))).andExpect(status().isForbidden());
        }
        assertThat(count("select count(*) from finance.system_payos_accounts")).isZero();
        assertThat(count("select count(*) from subscription.billing_bank_accounts")).isZero();
    }

    // ----- system PayOS -----

    /** Without a DB row the environment keys are reported. */
    @Test
    void environmentIsTheFallback() throws Exception {
        mockMvc.perform(get(BASE).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("ENVIRONMENT"))
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.clientIdLast4").value("ient"))
                .andExpect(jsonPath("$.environmentConfigured").value(true))
                .andExpect(jsonPath("$.webhookUrl").value(containsString("/api/v1/public/payos/webhooks/system")));
    }

    /** Connecting verifies with PayOS, stores encrypted keys, never echoes them, and audits without keys. */
    @Test
    void connectStoresEncryptedKeysAndNeverLeaksThem() throws Exception {
        String body = connect().andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("DATABASE"))
                .andExpect(jsonPath("$.clientIdLast4").value("7777"))
                .andExpect(jsonPath("$.apiKeyLast4").value("8888"))
                .andExpect(jsonPath("$.checksumKeyLast4").value("9999"))
                .andReturn().getResponse().getContentAsString();
        assertNoKeys(body);
        assertNoKeys(mockMvc.perform(get(BASE).header("Authorization", admin)).andReturn().getResponse().getContentAsString());
        ArgumentCaptor<Credentials> creds = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway).confirmWebhook(creds.capture(), contains("/api/v1/public/payos/webhooks/system"));
        assertThat(creds.getValue().clientId()).isEqualTo(CLIENT);
        assertThat(creds.getValue().checksumKey()).isEqualTo(CHECKSUM);
        assertThat(count("select count(*) from finance.system_payos_accounts where retired_at is null")).isEqualTo(1);
        String stored = jdbc.sql("select client_id_encrypted || api_key_encrypted || checksum_key_encrypted from finance.system_payos_accounts where retired_at is null")
                .query(String.class).single();
        assertNoKeys(stored);
        assertThat(count("select count(*) from platform.audit_logs where action_name = 'SYSTEM_PAYOS_CONNECTED' and entity_table = 'system_payos_accounts'")).isEqualTo(1);
        String audit = jdbc.sql("select coalesce(old_values::text, '') || coalesce(new_values::text, '') from platform.audit_logs where action_name = 'SYSTEM_PAYOS_CONNECTED'")
                .query(String.class).single();
        assertNoKeys(audit);
        mockMvc.perform(post(BASE + "/disconnect").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(pw(PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** A wrong password is a 400, counts as a failed attempt and calls nothing at PayOS. */
    @Test
    void wrongPasswordIsRejectedAndCounted() throws Exception {
        long before = count("select failed_login_count from identity.users where id = ?", adminId);
        connect("Wrong#Password1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Mật khẩu không đúng")));
        verify(gateway, never()).confirmWebhook(any(), anyString());
        assertThat(count("select count(*) from finance.system_payos_accounts")).isZero();
        assertThat(count("select failed_login_count from identity.users where id = ?", adminId)).isEqualTo(before + 1);
    }

    /** A temporarily locked admin gets 423. */
    @Test
    void lockedAdminGets423() throws Exception {
        flush();
        jdbc.sql("update identity.users set locked_until = now() + interval '10 minutes' where id = ?").param(adminId).update();
        entityManager.clear();
        connect().andExpect(status().isLocked());
        assertThat(count("select count(*) from finance.system_payos_accounts")).isZero();
    }

    /** When PayOS refuses the keys nothing is saved and the environment stays in effect. */
    @Test
    void failedVerificationSavesNothing() throws Exception {
        doThrow(new PayosException("20", "Sai khoá")).when(gateway).confirmWebhook(any(), anyString());
        connect().andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Không xác minh được với PayOS")))
                .andExpect(jsonPath("$.code").value("PAYOS_VERIFY_FAILED"));
        assertThat(count("select count(*) from finance.system_payos_accounts")).isZero();
        mockMvc.perform(get(BASE).header("Authorization", admin)).andExpect(jsonPath("$.source").value("ENVIRONMENT"));
    }

    /** Once connected, plan checkouts use the DB keys, remember the account, and its webhook key validates payments. */
    @Test
    void databaseKeysTakePrecedenceForPlanCheckoutAndWebhook() throws Exception {
        connect().andExpect(status().isOk());
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id(), tokenA);
        ArgumentCaptor<Credentials> creds = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway).createPaymentLink(creds.capture(), any());
        assertThat(creds.getValue().clientId()).isEqualTo(CLIENT);
        Long activeId = jdbc.sql("select id from finance.system_payos_accounts where retired_at is null").query(Long.class).single();
        assertThat(count("select system_account_id from finance.payos_checkouts where order_code = ?", orderCode)).isEqualTo(activeId);
        mockMvc.perform(get("/api/v1/teacher/billing").header("Authorization", tokenA))
                .andExpect(jsonPath("$.payosEnabled").value(true));

        postSystem(webhook(orderCode, request.amount(), "BADKEY", ENV_KEY)).andExpect(status().isBadRequest());
        assertThat(paymentStatus(request.id())).isEqualTo("PENDING");
        postSystem(webhook(orderCode, request.amount(), "GOODKEY", CHECKSUM)).andExpect(status().isOk());
        assertThat(paymentStatus(request.id())).isEqualTo("CONFIRMED");
    }

    /** Another client id cancels env links (cancel with env keys) but the late webhook of the old key is still recorded. */
    @Test
    void changingChannelCancelsOldLinksButKeepsLateMoney() throws Exception {
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id(), tokenA);
        connect().andExpect(status().isOk());
        assertThat(checkoutStatus(orderCode)).isEqualTo("CANCELLED");
        ArgumentCaptor<Credentials> creds = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway).cancelPaymentLink(creds.capture(), eq(orderCode), anyString());
        assertThat(creds.getValue().clientId()).isEqualTo("test-client");
        assertThat(jdbc.sql("select new_values ->> 'cancelledLinks' from platform.audit_logs where action_name = 'SYSTEM_PAYOS_CONNECTED'")
                .query(String.class).single()).isEqualTo("1");

        postSystem(webhook(orderCode, request.amount(), "LATE", ENV_KEY)).andExpect(status().isOk());
        assertThat(paymentStatus(request.id())).isEqualTo("CONFIRMED");
    }

    /** New keys of the same client id keep the open link, move it to the new row and erase the old keys. */
    @Test
    void sameChannelKeepsLinksAndErasesOldKeys() throws Exception {
        connect().andExpect(status().isOk());
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id(), tokenA);
        mockMvc.perform(put(BASE).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content(connectBody(PASSWORD, CLIENT, API, "sys-checksum-0000")))
                .andExpect(status().isOk());
        assertThat(checkoutStatus(orderCode)).isEqualTo("PENDING");
        Long activeId = jdbc.sql("select id from finance.system_payos_accounts where retired_at is null").query(Long.class).single();
        assertThat(count("select system_account_id from finance.payos_checkouts where order_code = ?", orderCode)).isEqualTo(activeId);
        assertThat(count("select count(*) from finance.system_payos_accounts where retired_at is not null and keys_erased_at is not null")).isEqualTo(1);
        postSystem(webhook(orderCode, request.amount(), "NEWKEY", "sys-checksum-0000")).andExpect(status().isOk());
        assertThat(paymentStatus(request.id())).isEqualTo("CONFIRMED");
    }

    /** Disconnect: 404 without a DB row; wrong password 400; success retires the row, cancels links, falls back to env. */
    @Test
    void disconnectFlow() throws Exception {
        mockMvc.perform(post(BASE + "/disconnect").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(pw(PASSWORD))).andExpect(status().isNotFound());
        connect().andExpect(status().isOk());
        PaymentRequestResponse request = planRequest(teacherA);
        long orderCode = planCheckout(request.id(), tokenA);

        mockMvc.perform(post(BASE + "/disconnect").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(pw("Wrong#Password1"))).andExpect(status().isBadRequest());
        assertThat(count("select count(*) from finance.system_payos_accounts where retired_at is null")).isEqualTo(1);

        String body = mockMvc.perform(post(BASE + "/disconnect").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content(pw(PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("ENVIRONMENT"))
                .andReturn().getResponse().getContentAsString();
        assertNoKeys(body);
        assertThat(count("select count(*) from finance.system_payos_accounts where retired_at is null")).isZero();
        assertThat(checkoutStatus(orderCode)).isEqualTo("CANCELLED");
        ArgumentCaptor<Credentials> creds = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway).cancelPaymentLink(creds.capture(), eq(orderCode), anyString());
        assertThat(creds.getValue().clientId()).isEqualTo(CLIENT);
        assertThat(count("select count(*) from platform.audit_logs where action_name = 'SYSTEM_PAYOS_DISCONNECTED'")).isEqualTo(1);
    }

    /** The retention job erases keys of rows retired more than 7 days ago, not recent ones nor the active row. */
    @Test
    void retentionErasesOldRetiredKeys() throws Exception {
        connect().andExpect(status().isOk());
        mockMvc.perform(put(BASE).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(connectBody(PASSWORD, "other-client-1111", "other-api-key-2", "other-checksum-3"))).andExpect(status().isOk());
        mockMvc.perform(put(BASE).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(connectBody(PASSWORD, "third-client-4444", "third-api-key-5", "third-checksum-6"))).andExpect(status().isOk());
        flush();
        // two retired rows (different channels keep keys): one old, one recent
        var ids = jdbc.sql("select id from finance.system_payos_accounts where retired_at is not null order by id").query(Long.class).list();
        assertThat(ids).hasSize(2);
        jdbc.sql("update finance.system_payos_accounts set retired_at = now() - interval '8 days' where id = ?").param(ids.get(0)).update();
        jdbc.sql("update finance.system_payos_accounts set retired_at = now() - interval '1 day' where id = ?").param(ids.get(1)).update();
        entityManager.clear();
        Map<String, Integer> deleted = retentionService.purgeExpired(java.time.Instant.now());
        assertThat(deleted.get("system_payos_keys")).isGreaterThanOrEqualTo(1);
        assertThat(count("select count(*) from finance.system_payos_accounts where id = ? and keys_erased_at is not null and client_id_encrypted is null", ids.get(0))).isEqualTo(1);
        assertThat(count("select count(*) from finance.system_payos_accounts where id = ? and keys_erased_at is null and client_id_encrypted is not null", ids.get(1))).isEqualTo(1);
        assertThat(count("select count(*) from finance.system_payos_accounts where retired_at is null and keys_erased_at is null")).isEqualTo(1);
    }

    /** Keys that cannot be decrypted fall back to env and are flagged. */
    @Test
    void unreadableKeysFallBackToEnvironment() throws Exception {
        connect().andExpect(status().isOk());
        flush();
        jdbc.sql("update finance.system_payos_accounts set client_id_encrypted = 'xxx' where retired_at is null").update();
        entityManager.clear();
        mockMvc.perform(get(BASE).header("Authorization", admin))
                .andExpect(jsonPath("$.storedKeysUnreadable").value(true))
                .andExpect(jsonPath("$.source").value("ENVIRONMENT"))
                .andExpect(jsonPath("$.lastError").value("Cần nhập lại khoá PayOS"));
        planCheckout(planRequest(teacherA).id(), tokenA);
        ArgumentCaptor<Credentials> creds = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway).createPaymentLink(creds.capture(), any());
        assertThat(creds.getValue().clientId()).isEqualTo("test-client");
    }

    /** A link of a row whose keys became unreadable is never reused: a new env link replaces it, the old one is closed. */
    @Test
    void linkOfUnreadableRowIsNotReused() throws Exception {
        connect().andExpect(status().isOk());
        PaymentRequestResponse request = planRequest(teacherA);
        long oldOrder = planCheckout(request.id(), tokenA);
        jdbc.sql("update finance.system_payos_accounts set client_id_encrypted = 'xxx' where retired_at is null").update();
        entityManager.clear();

        long newOrder = planCheckout(request.id(), tokenA);
        assertThat(newOrder).isNotEqualTo(oldOrder);
        ArgumentCaptor<Credentials> creds = ArgumentCaptor.forClass(Credentials.class);
        verify(gateway, times(2)).createPaymentLink(creds.capture(), any());
        assertThat(creds.getAllValues().get(1).clientId()).isEqualTo("test-client");
        assertThat(count("select count(*) from finance.payos_checkouts where order_code = ? and system_account_id is null", newOrder)).isEqualTo(1);
        assertThat(checkoutStatus(oldOrder)).isEqualTo("CANCELLED");
        verify(gateway, never()).cancelPaymentLink(any(), eq(oldOrder), anyString());
    }

    /** Connecting new keys over a row whose keys are unreadable closes that row's pending links locally. */
    @Test
    void connectOverUnreadableRowCancelsItsLinks() throws Exception {
        connect().andExpect(status().isOk());
        long orderCode = planCheckout(planRequest(teacherA).id(), tokenA);
        jdbc.sql("update finance.system_payos_accounts set client_id_encrypted = 'xxx' where retired_at is null").update();
        entityManager.clear();

        connect().andExpect(status().isOk());
        assertThat(checkoutStatus(orderCode)).isEqualTo("CANCELLED");
        verify(gateway, never()).cancelPaymentLink(any(), eq(orderCode), anyString());
        assertThat(jdbc.sql("select new_values ->> 'cancelledLinks' from platform.audit_logs where action_name = 'SYSTEM_PAYOS_CONNECTED' order by id desc limit 1")
                .query(String.class).single()).isEqualTo("1");
    }

    /** Re-verifying the webhook stores success or the last error on the DB row without turning PayOS off. */
    @Test
    void confirmWebhookStoresOutcome() throws Exception {
        connect().andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/payos/confirm-webhook").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.confirmed").value(true));
        assertThat(count("select count(*) from finance.system_payos_accounts where retired_at is null and webhook_confirmed_at is not null and last_error is null")).isEqualTo(1);
        doThrow(new PayosException("20", "Lỗi thử")).when(gateway).confirmWebhook(any(), anyString());
        mockMvc.perform(post("/api/v1/admin/payos/confirm-webhook").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.confirmed").value(false));
        assertThat(count("select count(*) from finance.system_payos_accounts where retired_at is null and last_error is not null")).isEqualTo(1);
        mockMvc.perform(get(BASE).header("Authorization", admin)).andExpect(jsonPath("$.configured").value(true));
    }

    /** Only pending, unexpired plan links of the source in effect are counted as open. */
    @Test
    void openCheckoutsCountsOnlyUnexpiredPending() throws Exception {
        Long teacherB = createTeacher("Giáo viên B");
        planCheckout(planRequest(teacherA).id(), tokenA);
        long expired = planCheckout(planRequest(teacherB).id(), bearer(teacherB, UserRole.TEACHER));
        flush();
        jdbc.sql("update finance.payos_checkouts set expires_at = now() - interval '1 hour' where order_code = ?").param(expired).update();
        entityManager.clear();
        mockMvc.perform(get(BASE).header("Authorization", admin)).andExpect(jsonPath("$.openCheckouts").value(1));
    }

    // ----- bank account -----

    /** Default: nothing configured, teachers see no account. */
    @Test
    void bankAccountDefaultsToNone() throws Exception {
        mockMvc.perform(get("/api/v1/admin/billing-account").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("NONE"));
        mockMvc.perform(get("/api/v1/teacher/billing").header("Authorization", tokenA))
                .andExpect(jsonPath("$.billingAccount").doesNotExist());
    }

    /** Saving normalises the holder, shows teachers the account and a QR, audits only the last 4 digits; reset clears it. */
    @Test
    void bankAccountSaveAndReset() throws Exception {
        mockMvc.perform(post("/api/v1/admin/billing-account/reset").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(pw(PASSWORD))).andExpect(status().isNotFound());
        PaymentRequestResponse request = planRequest(teacherA);
        mockMvc.perform(get("/api/v1/admin/billing-account").header("Authorization", admin))
                .andExpect(jsonPath("$.pendingTransferRequests").value(1));
        mockMvc.perform(put("/api/v1/admin/billing-account").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(bankBody(PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("DATABASE"))
                .andExpect(jsonPath("$.accountHolderName").value("CONG TY EDUSCRIB"));
        mockMvc.perform(get("/api/v1/teacher/billing").header("Authorization", tokenA))
                .andExpect(jsonPath("$.billingAccount.accountNumber").value("0123456789"))
                .andExpect(jsonPath("$.payments[0].vietQrUrl").value(containsString("970436-0123456789")));
        String audit = jdbc.sql("select coalesce(old_values::text, '') || new_values::text from platform.audit_logs where action_name = 'BILLING_ACCOUNT_UPDATED'")
                .query(String.class).single();
        assertThat(audit).contains("6789").doesNotContain("0123456789");
        assertThat(request.id()).isNotNull();

        mockMvc.perform(post("/api/v1/admin/billing-account/reset").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(pw(PASSWORD)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("NONE"));
        mockMvc.perform(get("/api/v1/teacher/billing").header("Authorization", tokenA))
                .andExpect(jsonPath("$.billingAccount").doesNotExist());
        assertThat(count("select count(*) from platform.audit_logs where action_name = 'BILLING_ACCOUNT_RESET'")).isEqualTo(1);
    }

    /** Invalid bank input is a 400 and nothing is written. */
    @Test
    void bankAccountValidation() throws Exception {
        String[] bodies = {
                "{\"bankBin\":\"97043\",\"bankShortName\":\"VCB\",\"accountNumber\":\"123456\",\"accountHolderName\":\"A\",\"currentPassword\":\"" + PASSWORD + "\"}",
                "{\"bankBin\":\"970436\",\"bankShortName\":\"VCB\",\"accountNumber\":\"12-34\",\"accountHolderName\":\"A\",\"currentPassword\":\"" + PASSWORD + "\"}",
                "{\"bankBin\":\"970436\",\"bankShortName\":\"VCB\",\"accountNumber\":\"123456\",\"accountHolderName\":\"A\"}"};
        for (String body : bodies) {
            mockMvc.perform(put("/api/v1/admin/billing-account").header("Authorization", admin)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        assertThat(count("select count(*) from subscription.billing_bank_accounts")).isZero();
    }

    /** A wrong password on the bank account is a 400 and counts as a failed attempt. */
    @Test
    void bankAccountWrongPassword() throws Exception {
        long before = count("select failed_login_count from identity.users where id = ?", adminId);
        mockMvc.perform(put("/api/v1/admin/billing-account").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(bankBody("Wrong#Password1"))).andExpect(status().isBadRequest());
        assertThat(count("select count(*) from subscription.billing_bank_accounts")).isZero();
        assertThat(count("select failed_login_count from identity.users where id = ?", adminId)).isEqualTo(before + 1);
    }

    // ----- helpers -----

    /** Asserts a text contains none of the full system keys. */
    private static void assertNoKeys(String text) {
        assertThat(text).doesNotContain(CLIENT).doesNotContain(API).doesNotContain(CHECKSUM);
    }

    /** Password-only request body. */
    private static String pw(String password) {
        return "{\"currentPassword\":\"" + password + "\"}";
    }

    /** Connect request body with the default system keys. */
    private static String connectBody(String password) {
        return connectBody(password, CLIENT, API, CHECKSUM);
    }

    /** Connect request body. */
    private static String connectBody(String password, String client, String api, String checksum) {
        return "{\"clientId\":\"" + client + "\",\"apiKey\":\"" + api + "\",\"checksumKey\":\"" + checksum
                + "\",\"currentPassword\":\"" + password + "\"}";
    }

    /** PUT the default keys with the correct password. */
    private ResultActions connect() throws Exception {
        return connect(PASSWORD);
    }

    /** PUT the default keys with the given password. */
    private ResultActions connect(String password) throws Exception {
        return mockMvc.perform(put(BASE).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(connectBody(password)));
    }

    /** Bank account request body. */
    private static String bankBody(String password) {
        return "{\"bankBin\":\"970436\",\"bankShortName\":\"Vietcombank\",\"accountNumber\":\"0123456789\","
                + "\"accountHolderName\":\"  cong ty  eduscrib \",\"currentPassword\":\"" + password + "\"}";
    }

    /** Sets up the plan price and a pending STUDIO monthly request of the teacher. */
    private PaymentRequestResponse planRequest(Long teacher) {
        long prices = jdbc.sql("select count(*) from subscription.subscription_plan_prices p join subscription.subscription_plans s on s.id = p.plan_id where s.plan_code = 'STUDIO' and p.billing_cycle = 'MONTHLY'")
                .query(Long.class).single();
        if (prices == 0) {
            subscriptionService.addPrice(adminId, "STUDIO", new PlanPriceRequest("MONTHLY", 399_000L, null));
        }
        return billingService.requestPlan(teacher, "STUDIO", "MONTHLY");
    }

    /** Opens a PayOS checkout for the plan request; returns the order code. */
    private long planCheckout(Long paymentId, String token) throws Exception {
        String body = mockMvc.perform(post("/api/v1/teacher/billing/requests/{id}/payos-checkout", paymentId).header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        flush();
        return jdbc.sql("select order_code from finance.payos_checkouts where public_token = ?")
                .param(JSON.readTree(body).path("ref").asString()).query(Long.class).single();
    }

    /** Builds a webhook body signed with the key. */
    private static String webhook(long orderCode, long amount, String reference, String key) {
        ObjectNode data = JSON.createObjectNode();
        data.put("orderCode", orderCode);
        data.put("amount", amount);
        data.put("description", "HP260001");
        data.put("accountNumber", "12345678");
        data.put("reference", reference);
        data.put("transactionDateTime", "2026-10-12 10:15:00");
        data.put("currency", "VND");
        data.put("paymentLinkId", "plink-" + orderCode);
        data.put("code", "00");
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

    /** POSTs a webhook to the system URL. */
    private ResultActions postSystem(String body) throws Exception {
        return mockMvc.perform(post("/api/v1/public/payos/webhooks/system").contentType(MediaType.APPLICATION_JSON).content(body));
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

    /** checkout_status of a checkout. */
    private String checkoutStatus(long orderCode) {
        flush();
        return jdbc.sql("select checkout_status from finance.payos_checkouts where order_code = ?").param(orderCode).query(String.class).single();
    }

    /** payment_status of a subscription payment. */
    private String paymentStatus(Long paymentId) {
        flush();
        return jdbc.sql("select payment_status from subscription.subscription_payments where id = ?").param(paymentId).query(String.class).single();
    }
}
