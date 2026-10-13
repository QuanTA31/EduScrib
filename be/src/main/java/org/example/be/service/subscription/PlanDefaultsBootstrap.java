package org.example.be.service.subscription;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Production only: gives a fresh database usable starting values for the four plans (limits, features, descriptions,
 * prices) and raises the default storage add-on prices, so the admin does not have to configure them by hand.
 * Every step is idempotent and only fills what is still empty / still at the seed value, so anything the admin edits
 * at /admin/plans is never overwritten. Runs after AdminBootstrap because prices need the admin as their author.
 * (Dev data comes from DevDataSeeder; tests keep the empty plans created by the baseline migrations.)
 */
@Slf4j
@Component
@Profile("prod")
@Order(2)
@RequiredArgsConstructor
public class PlanDefaultsBootstrap implements ApplicationRunner {

    private static final long MIB = 1024L * 1024L;
    private static final long GIB = 1024L * MIB;

    private final JdbcClient jdbc;
    private final SubscriptionService subscriptionService;

    /** Seeds plan defaults and add-on prices; does nothing when the admin account does not exist yet. */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).optional().orElse(null);
        if (adminId == null) {
            log.warn("Skipping default plan setup: the admin account does not exist yet");
            return;
        }
        seedLimits();
        seedFeatures();
        seedDescriptions();
        seedPrices(adminId);
        raiseAddonPrices();
    }

    /** Inserts the default limits of every plan that has none yet (null = unlimited). */
    private void seedLimits() {
        Map<String, Long> studio = new HashMap<>();
        studio.put("MAX_ACTIVE_STUDENTS", null);
        studio.put("MAX_OPEN_CLASSES", null);
        studio.put("MAX_STORAGE_BYTES", 50L * GIB);
        Map<String, Map<String, Long>> limits = Map.of(
                "FREE", Map.of("MAX_ACTIVE_STUDENTS", 20L, "MAX_OPEN_CLASSES", 3L, "MAX_RECEIPTS_PER_MONTH", 20L,
                        "MAX_STORAGE_BYTES", 500L * MIB),
                "BASIC", Map.of("MAX_ACTIVE_STUDENTS", 80L, "MAX_OPEN_CLASSES", 20L, "MAX_STORAGE_BYTES", 5L * GIB),
                "PRO", Map.of("MAX_ACTIVE_STUDENTS", 200L, "MAX_OPEN_CLASSES", 50L, "MAX_STORAGE_BYTES", 20L * GIB),
                "STUDIO", studio);
        limits.forEach((plan, values) -> {
            if (planHas("subscription_plan_limits", plan)) {
                return;
            }
            values.forEach((code, value) -> jdbc.sql("""
                    insert into subscription.subscription_plan_limits (plan_id, limit_code, limit_value)
                    select id, ?, ? from subscription.subscription_plans where plan_code = ?
                    on conflict do nothing
                    """).params(code, value, plan).update());
            log.info("Seeded default limits of plan {}", plan);
        });
    }

    /** Inserts the default features of every paid plan that has none yet. */
    private void seedFeatures() {
        Map<String, List<String>> features = Map.of(
                "BASIC", List.of("RECEIPT_WITHOUT_BRANDING", "PAYMENT_REMINDER_EMAIL", "TEACHER_PUBLIC_PAGE"),
                "PRO", List.of("RECEIPT_WITHOUT_BRANDING", "PAYMENT_REMINDER_EMAIL", "TEACHER_PUBLIC_PAGE", "CUSTOM_GRADEBOOK"),
                "STUDIO", List.of("RECEIPT_WITHOUT_BRANDING", "PAYMENT_REMINDER_EMAIL", "TEACHER_PUBLIC_PAGE", "CUSTOM_GRADEBOOK",
                        "PRIORITY_SUPPORT"));
        features.forEach((plan, codes) -> {
            if (planHas("subscription_plan_features", plan)) {
                return;
            }
            codes.forEach(code -> jdbc.sql("""
                    insert into subscription.subscription_plan_features (plan_id, feature_code)
                    select id, ? from subscription.subscription_plans where plan_code = ? on conflict do nothing
                    """).params(code, plan).update());
            log.info("Seeded default features of plan {}", plan);
        });
    }

    /** Fills the description of plans that have none. */
    private void seedDescriptions() {
        Map<String, String> descriptions = Map.of(
                "FREE", "Cho giáo viên mới bắt đầu, quản lý lớp nhỏ",
                "BASIC", "Cho gia sư có nhiều lớp, thêm nhắc học phí và trang giới thiệu riêng",
                "PRO", "Đầy đủ công cụ cho gia sư chuyên nghiệp",
                "STUDIO", "Không giới hạn học viên và lớp, hỗ trợ ưu tiên");
        descriptions.forEach((plan, text) -> jdbc.sql("""
                update subscription.subscription_plans set plan_description = ?
                where plan_code = ? and plan_description is null
                """).params(text, plan).update());
    }

    /** Adds the first monthly and yearly price (yearly = 10 x monthly) of each paid plan that has no price yet. */
    private void seedPrices(Long adminId) {
        Map<String, Long> monthly = Map.of("BASIC", 99_000L, "PRO", 199_000L, "STUDIO", 399_000L);
        monthly.forEach((plan, amount) -> {
            seedPrice(adminId, plan, "MONTHLY", amount);
            seedPrice(adminId, plan, "YEARLY", amount * 10);
        });
    }

    /** First price of a cycle takes effect immediately (no 30-day notice), so it is only added when none exists. */
    private void seedPrice(Long adminId, String plan, String cycle, long amount) {
        long existing = jdbc.sql("""
                select count(*) from subscription.subscription_plan_prices p
                join subscription.subscription_plans sp on sp.id = p.plan_id
                where sp.plan_code = ? and p.billing_cycle = ?
                """).params(plan, cycle).query(Long.class).single();
        if (existing == 0) {
            subscriptionService.addPrice(adminId, plan, new PlanPriceRequest(cycle, amount, null));
            log.info("Seeded default {} price of plan {}: {}", cycle, plan, amount);
        }
    }

    /**
     * Raises the seeded add-on prices (about 3,000 VND/GB/month of disk cost) to 6,000-7,000 VND/GB; only rows still at
     * the baseline seed values are changed, so prices edited by the admin stay.
     */
    private void raiseAddonPrices() {
        // code, old monthly, old yearly, new monthly, new yearly (yearly = 10 x monthly)
        long[][] tiers = {
                {15_000, 150_000, 35_000, 350_000},
                {29_000, 290_000, 65_000, 650_000},
                {59_000, 590_000, 150_000, 1_500_000},
                {99_000, 990_000, 299_000, 2_990_000}};
        String[] codes = {"PLUS_5GB", "PLUS_10GB", "PLUS_25GB", "PLUS_50GB"};
        for (int i = 0; i < codes.length; i++) {
            long[] t = tiers[i];
            int changed = jdbc.sql("""
                    update subscription.storage_addons set monthly_price = ?, yearly_price = ?
                    where addon_code = ? and monthly_price = ? and yearly_price = ?
                    """).params(t[2], t[3], codes[i], t[0], t[1]).update();
            if (changed > 0) {
                log.info("Raised price of add-on {} to {} / {}", codes[i], t[2], t[3]);
            }
        }
    }

    /** True when the plan already has at least one row in the given plan child table. */
    private boolean planHas(String table, String planCode) {
        return jdbc.sql("select count(*) from subscription." + table + " t join subscription.subscription_plans sp on sp.id = t.plan_id where sp.plan_code = ?")
                .param(planCode).query(Long.class).single() > 0;
    }
}
