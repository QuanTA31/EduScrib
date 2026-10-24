package org.example.be.service.subscription;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.service.PasswordConfirmation;
import org.example.be.config.EduscribProperties;
import org.example.be.dto.subscription.SubscriptionDtos.AdminBillingAccountResponse;
import org.example.be.dto.subscription.SubscriptionDtos.BillingAccountUpdateRequest;
import org.example.be.exception.ApiException;
import org.example.be.service.audit.AuditLogService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * EduScrib's bank account that receives plan payments (VietQR on the teachers' payment requests). The admin's account
 * stored in {@code subscription.billing_bank_accounts} (at most one row) takes precedence; the environment values
 * ({@code eduscrib.billing.*}) are the fallback. Saving and resetting re-check the admin's password and are audited
 * without the full account number or the holder name.
 */
@Service
@RequiredArgsConstructor
public class BillingAccountService {

    public static final String SOURCE_DATABASE = "DATABASE";
    public static final String SOURCE_ENVIRONMENT = "ENVIRONMENT";
    public static final String SOURCE_NONE = "NONE";

    private final JdbcClient jdbc;
    private final AuditLogService auditLogService;
    private final EduscribProperties properties;
    private final PasswordConfirmation passwordConfirmation;
    private final TransactionTemplate transactions;

    /** Receiving account in effect; source is DATABASE or ENVIRONMENT. */
    public record ActiveBillingAccount(String bankBin, String bankShortName, String accountNumber,
                                       String accountHolderName, String source) {
    }

    /** Row of subscription.billing_bank_accounts. */
    private record StoredAccount(Long id, String bankBin, String bankShortName, String accountNumber,
                                 String accountHolderName, Instant updatedAt) {
    }

    /** Account in effect: the row entered by the admin, otherwise the environment values when set, otherwise empty. */
    @Transactional(readOnly = true)
    public Optional<ActiveBillingAccount> active() {
        Optional<StoredAccount> stored = stored(false);
        if (stored.isPresent()) {
            StoredAccount a = stored.get();
            return Optional.of(new ActiveBillingAccount(a.bankBin(), a.bankShortName(), a.accountNumber(),
                    a.accountHolderName(), SOURCE_DATABASE));
        }
        return environment();
    }

    /** Account in effect for the admin screen, with the number of plan payment requests still pending. */
    @Transactional(readOnly = true)
    public AdminBillingAccountResponse adminView() {
        long pending = jdbc.sql("select count(*) from subscription.subscription_payments where payment_status = 'PENDING'")
                .query(Long.class).single();
        boolean envConfigured = environment().isPresent();
        Optional<StoredAccount> stored = stored(false);
        if (stored.isPresent()) {
            StoredAccount a = stored.get();
            return new AdminBillingAccountResponse(SOURCE_DATABASE, a.bankBin(), a.bankShortName(), a.accountNumber(),
                    a.accountHolderName(), a.updatedAt(), envConfigured, pending);
        }
        return environment()
                .map(a -> new AdminBillingAccountResponse(SOURCE_ENVIRONMENT, a.bankBin(), a.bankShortName(),
                        a.accountNumber(), a.accountHolderName(), null, true, pending))
                .orElseGet(() -> new AdminBillingAccountResponse(SOURCE_NONE, null, null, null, null, null, false, pending));
    }

    /**
     * Saves the receiving account entered by the admin (insert or replace the single row). Not {@code @Transactional}:
     * the password is checked first so a wrong attempt is committed to the failure counter, then the upsert and the
     * audit row run in one transaction. Pending requests show the new account's VietQR right away (built on read).
     *
     * @throws ApiException 400 wrong password; 423 temporarily locked
     */
    public AdminBillingAccountResponse save(Long adminId, BillingAccountUpdateRequest request) {
        passwordConfirmation.require(adminId, request.currentPassword());
        String bankBin = request.bankBin().trim();
        String bankShortName = request.bankShortName().trim();
        String accountNumber = request.accountNumber().trim();
        String holder = request.accountHolderName().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        return transactions.execute(tx -> {
            Optional<StoredAccount> old = stored(true);
            Long id = jdbc.sql("""
                            insert into subscription.billing_bank_accounts
                              (singleton, bank_bin, bank_short_name, account_number, account_holder_name, updated_by_user_id)
                            values (true, ?, ?, ?, ?, ?)
                            on conflict (singleton) do update set bank_bin = excluded.bank_bin,
                              bank_short_name = excluded.bank_short_name, account_number = excluded.account_number,
                              account_holder_name = excluded.account_holder_name,
                              updated_by_user_id = excluded.updated_by_user_id
                            returning id
                            """)
                    .params(bankBin, bankShortName, accountNumber, holder, adminId)
                    .query(Long.class).single();
            Map<String, Object> newValues = auditValues(bankBin, bankShortName, accountNumber);
            newValues.put("holderChanged", old.map(a -> !Objects.equals(a.accountHolderName(), holder)).orElse(true));
            auditLogService.record(adminId, null, "BILLING_ACCOUNT_UPDATED", "billing_bank_accounts", id,
                    old.map(a -> auditValues(a.bankBin(), a.bankShortName(), a.accountNumber())).orElse(null), newValues);
            return adminView();
        });
    }

    /**
     * Deletes the account entered in the app so the environment values (or none) apply again. Password first, as in
     * {@link #save}; audited.
     *
     * @throws ApiException 404 when no account is stored; 400 wrong password; 423 temporarily locked
     */
    public AdminBillingAccountResponse reset(Long adminId, String password) {
        passwordConfirmation.require(adminId, password);
        return transactions.execute(tx -> {
            StoredAccount old = stored(true).orElseThrow(() -> ApiException.notFound("tài khoản nhận tiền"));
            jdbc.sql("delete from subscription.billing_bank_accounts where id = ?").param(old.id()).update();
            auditLogService.record(adminId, null, "BILLING_ACCOUNT_RESET", "billing_bank_accounts", old.id(),
                    auditValues(old.bankBin(), old.bankShortName(), old.accountNumber()),
                    Map.of("fallback", environment().isPresent() ? SOURCE_ENVIRONMENT : SOURCE_NONE));
            return adminView();
        });
    }

    /** The stored row, optionally row-locked ({@code for update}). */
    private Optional<StoredAccount> stored(boolean lock) {
        return jdbc.sql("""
                        select id, bank_bin, bank_short_name, account_number, account_holder_name, updated_at
                        from subscription.billing_bank_accounts
                        """ + (lock ? " for update" : ""))
                .query(BillingAccountService::mapRow).optional();
    }

    /** Environment account (eduscrib.billing.*) when the BIN and account number are set. */
    private Optional<ActiveBillingAccount> environment() {
        EduscribProperties.Billing billing = properties.billing();
        return billing != null && billing.configured()
                ? Optional.of(new ActiveBillingAccount(billing.bankBin(), billing.bankShortName(), billing.accountNumber(),
                        billing.accountHolderName(), SOURCE_ENVIRONMENT))
                : Optional.empty();
    }

    /** Audit fields of an account: bank and the last 4 characters of the number only. */
    private static Map<String, Object> auditValues(String bankBin, String bankShortName, String accountNumber) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("bankBin", bankBin);
        values.put("bankShortName", bankShortName);
        values.put("accountNumberLast4", accountNumber.length() <= 4 ? accountNumber
                : accountNumber.substring(accountNumber.length() - 4));
        return values;
    }

    /** Maps a stored row. */
    private static StoredAccount mapRow(ResultSet rs, int rowNum) throws SQLException {
        Timestamp updatedAt = rs.getTimestamp("updated_at");
        return new StoredAccount(rs.getLong("id"), rs.getString("bank_bin"), rs.getString("bank_short_name"),
                rs.getString("account_number"), rs.getString("account_holder_name"),
                updatedAt == null ? null : updatedAt.toInstant());
    }
}
