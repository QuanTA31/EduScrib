package org.example.be;

import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** Baseline Flyway V1-V8: schemas, tables, views, triggers, soft-delete columns, seed data and the PayOS sequence. */
class DatabaseSchemaTest extends IntegrationTest {

    private static final long GIB = 1024L * 1024 * 1024;

    @Autowired
    private JdbcClient jdbc;

    /** Exactly the six application schemas exist. */
    @Test
    void onlyTheSixApplicationSchemasExist() {
        Set<String> schemas = jdbc.sql("""
                        select nspname from pg_namespace
                        where nspname not like 'pg\\_%' and nspname not in ('information_schema', 'public')
                        """)
                .query(String.class).list().stream().collect(Collectors.toSet());
        assertThat(schemas).containsExactlyInAnyOrder("classroom", "finance", "identity", "learning", "platform", "subscription");
    }

    /** Table counts per schema match the design (82 in total). */
    @Test
    void tableCountPerSchema() {
        Map<String, Long> counts = jdbc.sql("""
                        select table_schema, count(*) from information_schema.tables
                        where table_type = 'BASE TABLE'
                          and table_schema in ('identity', 'classroom', 'learning', 'finance', 'subscription', 'platform')
                        group by table_schema
                        """)
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getLong(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        assertThat(counts).containsEntry("identity", 13L).containsEntry("classroom", 9L).containsEntry("learning", 24L)
                .containsEntry("finance", 17L).containsEntry("subscription", 10L).containsEntry("platform", 9L);
        assertThat(counts.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(82L);
    }

    /** The ten views exist per schema and each can be selected from. */
    @Test
    void viewsExistAndAreQueryable() {
        List<String> expected = List.of(
                "classroom.public_teacher_open_classes_view", "finance.tuition_invoice_balances_view",
                "identity.public_teacher_experiences_view", "identity.public_teacher_profiles_view",
                "learning.enrollment_final_grades_view", "learning.enrollment_grade_component_scores_view",
                "learning.student_visible_grades_view", "subscription.public_subscription_plans_view",
                "subscription.teacher_current_subscriptions_view", "subscription.teacher_usage_counters_view");
        List<String> actual = jdbc.sql("""
                        select table_schema || '.' || table_name from information_schema.views
                        where table_schema in ('identity', 'classroom', 'learning', 'finance', 'subscription', 'platform')
                        order by 1
                        """)
                .query(String.class).list();
        assertThat(actual).containsExactlyInAnyOrderElementsOf(expected);
        for (String view : expected) {
            jdbc.sql("select * from " + view + " limit 0").query().listOfRows();
        }
    }

    /** Merged-away tables and the dropped column no longer exist. */
    @Test
    void droppedTablesAndColumnAreGone() {
        for (String table : List.of("identity.email_verification_tokens", "platform.user_notification_preferences",
                "identity.teacher_student_comments", "learning.test_attempt_answer_choices", "classroom.class_join_codes",
                "finance.payment_receipts", "finance.payment_reminder_deliveries")) {
            assertThat(jdbc.sql("select to_regclass(?) is null").param(table).query(Boolean.class).single())
                    .as(table).isTrue();
        }
        assertThat(jdbc.sql("""
                select count(*) from information_schema.columns
                where table_schema = 'learning' and table_name = 'test_attempts' and column_name = 'automatic_score'
                """).query(Long.class).single()).isZero();
    }

    /** Every table with updated_at has the set_updated_at trigger; the two protection triggers exist. */
    @Test
    void triggersArePresent() {
        List<String> missing = jdbc.sql("""
                        select t.table_schema || '.' || t.table_name
                        from information_schema.tables t
                        join information_schema.columns c on c.table_schema = t.table_schema and c.table_name = t.table_name
                          and c.column_name = 'updated_at'
                        where t.table_type = 'BASE TABLE'
                          and t.table_schema in ('identity', 'classroom', 'learning', 'finance', 'subscription', 'platform')
                          and not exists (
                            select 1 from pg_trigger tg
                            join pg_class cl on cl.oid = tg.tgrelid
                            join pg_namespace ns on ns.oid = cl.relnamespace
                            join pg_proc pr on pr.oid = tg.tgfoid
                            join pg_namespace pns on pns.oid = pr.pronamespace
                            where not tg.tgisinternal and ns.nspname = t.table_schema and cl.relname = t.table_name
                              and pns.nspname = 'platform' and pr.proname = 'set_updated_at')
                        """)
                .query(String.class).list();
        assertThat(missing).isEmpty();
        List<String> names = jdbc.sql("select tgname from pg_trigger where not tgisinternal").query(String.class).list();
        assertThat(names).contains("trg_users_protect_system_admin", "trg_audit_logs_append_only");
    }

    /** Exactly 21 tables are soft-deletable. */
    @Test
    void softDeleteTableCount() {
        assertThat(jdbc.sql("""
                select count(*) from information_schema.columns c
                join information_schema.tables t on t.table_schema = c.table_schema and t.table_name = c.table_name
                  and t.table_type = 'BASE TABLE'
                where c.column_name = 'deleted_at'
                  and c.table_schema in ('identity', 'classroom', 'learning', 'finance', 'subscription', 'platform')
                """).query(Long.class).single()).isEqualTo(21L);
    }

    /** Seed: four plans in order, only FREE is the default, and no limits, features or prices (tests rely on empty plans). */
    @Test
    void seededPlansAndEmptyPlanConfiguration() {
        List<Map<String, Object>> plans = jdbc.sql("""
                select plan_code, display_order, is_default_plan from subscription.subscription_plans order by display_order
                """).query().listOfRows();
        assertThat(plans).extracting(r -> r.get("plan_code")).containsExactly("FREE", "BASIC", "PRO", "STUDIO");
        assertThat(plans).extracting(r -> ((Number) r.get("display_order")).intValue()).containsExactly(1, 2, 3, 4);
        assertThat(plans).extracting(r -> r.get("is_default_plan")).containsExactly(true, false, false, false);
        for (String table : List.of("subscription_plan_limits", "subscription_plan_features", "subscription_plan_prices")) {
            assertThat(jdbc.sql("select count(*) from subscription." + table).query(Long.class).single()).as(table).isZero();
        }
    }

    /** Seed: the four storage add-ons with their sizes and prices. */
    @Test
    void seededStorageAddons() {
        List<Map<String, Object>> rows = jdbc.sql("""
                select addon_code, extra_bytes, monthly_price, yearly_price, is_active
                from subscription.storage_addons order by extra_bytes
                """).query().listOfRows();
        assertThat(rows).extracting(r -> r.get("addon_code")).containsExactly("PLUS_5GB", "PLUS_10GB", "PLUS_25GB", "PLUS_50GB");
        assertThat(rows).extracting(r -> ((Number) r.get("extra_bytes")).longValue())
                .containsExactly(5 * GIB, 10 * GIB, 25 * GIB, 50 * GIB);
        assertThat(rows).extracting(r -> ((Number) r.get("monthly_price")).longValue())
                .containsExactly(15_000L, 29_000L, 59_000L, 99_000L);
        assertThat(rows).extracting(r -> ((Number) r.get("yearly_price")).longValue())
                .containsExactly(150_000L, 290_000L, 590_000L, 990_000L);
        assertThat(rows).extracting(r -> r.get("is_active")).containsOnly(true);
    }

    /** The PayOS order-code sequence starts at 1,000,000,001 or later. */
    @Test
    void payosOrderCodeSequenceStartsHigh() {
        assertThat(jdbc.sql("select nextval('finance.payos_order_code_seq')").query(Long.class).single())
                .isGreaterThanOrEqualTo(1_000_000_001L);
    }
}
