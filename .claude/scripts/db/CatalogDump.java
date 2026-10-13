import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dumps the PostgreSQL catalog of an EduScrib database as sorted text lines so two databases
 * (e.g. the old V1-V17 schema and the squashed baseline) can be compared with {@code diff}.
 *
 * <p>Usage (JDK 21 single-file launch, JDBC driver from the local Maven repository):
 * <pre>
 * java -cp ~/.m2/repository/org/postgresql/postgresql/42.7.13/postgresql-42.7.13.jar \
 *      .claude/scripts/db/CatalogDump.java eduscrib_test out.txt [--map-legacy]
 * </pre>
 * Connects to {@code jdbc:postgresql://localhost:5432/<database>} as {@code DB_USERNAME} (default
 * {@code postgres}) with {@code DB_PASSWORD} or the {@code password:} line of {@code be/config/application.yml}.
 * {@code --map-legacy} renames objects of the pre-2026-10-13 schemas to the 6-schema layout before writing.
 */
public class CatalogDump {

    /** Old {@code schema.object} names and the schema they moved to in the 2026-10-13 baseline. */
    private static final Map<String, String> LEGACY_OBJECTS = new LinkedHashMap<>();

    static {
        legacy("profile", "identity", "teacher_profiles", "teacher_experiences", "students", "teacher_students",
                "student_profile_claim_invites", "teacher_student_comments");
        legacy("portfolio", "classroom", "enrollment_leads");
        legacy("assessment", "learning", "question_topics", "questions", "question_choices", "tests", "test_questions",
                "test_generation_rules", "test_share_links", "test_attempts", "test_attempt_answers", "test_class_assignments",
                "test_attempt_answer_choices");
        legacy("grading", "learning", "grade_components", "grade_items", "grade_item_scores", "class_grade_settings",
                "grade_structure_templates", "enrollment_grade_component_scores_view", "enrollment_final_grades_view",
                "student_visible_grades_view");
        legacy("material", "learning", "material_folders", "materials", "material_tags", "material_tag_links",
                "material_class_shares", "material_student_shares");
        legacy("reporting", "learning", "report_templates", "report_exports", "monthly_student_reports");
        legacy("payment", "finance", "teacher_payos_accounts", "payos_checkouts", "payos_transactions", "payos_order_code_seq");
        legacy("administration", "platform", "user_feedback", "user_feedback_attachments", "user_feedback_replies",
                "account_cleanup_cases", "personal_data_deletion_requests", "audit_logs");
        legacy("notification", "platform", "in_app_notifications", "email_deliveries", "user_notification_preferences");
        legacy("common", "platform", "stored_files", "set_updated_at", "protect_system_admin", "prevent_audit_log_changes");
        legacy("public_site", "identity", "public_teacher_profiles_view", "public_teacher_experiences_view");
        legacy("public_site", "classroom", "public_teacher_open_classes_view");
        legacy("public_site", "subscription", "public_subscription_plans_view");
    }

    /**
     * Registers legacy objects of one old schema that moved to a new schema.
     *
     * @param oldSchema schema name before the squash
     * @param newSchema schema name after the squash
     * @param objects   table, view, sequence or function names (unchanged by the move)
     */
    private static void legacy(String oldSchema, String newSchema, String... objects) {
        for (String object : objects) {
            LEGACY_OBJECTS.put(oldSchema + "." + object, newSchema + "." + object);
        }
    }

    /** Regex matching any registered legacy {@code schema.object} as a whole word. */
    private static final Pattern LEGACY_PATTERN = Pattern.compile(
            "\\b(" + String.join("|", LEGACY_OBJECTS.keySet().stream().map(Pattern::quote).toList()) + ")\\b");

    /**
     * Entry point.
     *
     * @param args database name, output file and optional {@code --map-legacy}
     * @throws Exception on connection, query or file errors
     */
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: CatalogDump <database> <outFile> [--map-legacy]");
            System.exit(2);
        }
        boolean mapLegacy = args.length > 2 && "--map-legacy".equals(args[2]);
        List<String> lines = new ArrayList<>();
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://localhost:5432/" + args[0], dbUser(), dbPassword())) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET search_path = pg_catalog");
            }
            dump(connection, lines);
        }
        List<String> out = lines.stream()
                .map(line -> mapLegacy ? mapLegacy(line) : line)
                .sorted()
                .toList();
        Files.write(Path.of(args[1]), out, StandardCharsets.UTF_8);
        System.out.println("Wrote " + out.size() + " lines to " + args[1]);
    }

    /**
     * Replaces every legacy {@code schema.object} in a line with its new qualified name.
     *
     * @param line catalog line
     * @return the mapped line
     */
    private static String mapLegacy(String line) {
        Matcher matcher = LEGACY_PATTERN.matcher(line);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(result, Matcher.quoteReplacement(LEGACY_OBJECTS.get(matcher.group(1))));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /** SQL fragment excluding system schemas and {@code public}. */
    private static final String USER_SCHEMA = "n.nspname NOT LIKE 'pg\\_%' AND n.nspname NOT IN ('information_schema', 'public')";

    /**
     * Reads every catalog section into {@code lines}.
     *
     * @param connection open connection with {@code search_path = pg_catalog}
     * @param lines      sink for the unsorted lines
     * @throws SQLException on query errors
     */
    private static void dump(Connection connection, List<String> lines) throws SQLException {
        query(connection, lines, "SELECT 'SCHEMA ' || n.nspname FROM pg_namespace n WHERE " + USER_SCHEMA);
        query(connection, lines, """
                SELECT CASE c.relkind WHEN 'r' THEN 'TABLE ' WHEN 'v' THEN 'VIEW ' ELSE 'RELATION ' || c.relkind::text || ' ' END
                       || n.nspname || '.' || c.relname
                       || CASE WHEN c.relkind = 'v'
                               THEN ' ' || regexp_replace(pg_get_viewdef(c.oid, true), '\\s+', ' ', 'g') ELSE '' END
                FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE c.relkind IN ('r', 'v', 'm', 'p') AND\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'COLUMN ' || n.nspname || '.' || c.relname || '.' || a.attname
                       || ' #' || row_number() OVER (PARTITION BY c.oid ORDER BY a.attnum)
                       || ' ' || format_type(a.atttypid, a.atttypmod)
                       || CASE WHEN a.attnotnull THEN ' NOT NULL' ELSE '' END
                       || CASE WHEN a.attidentity::text <> '' THEN ' IDENTITY ' || a.attidentity::text ELSE '' END
                       || CASE WHEN a.attgenerated::text <> '' THEN ' GENERATED' ELSE '' END
                       || COALESCE(' DEFAULT ' || pg_get_expr(d.adbin, d.adrelid), '')
                FROM pg_attribute a
                JOIN pg_class c ON c.oid = a.attrelid
                JOIN pg_namespace n ON n.oid = c.relnamespace
                LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
                WHERE a.attnum > 0 AND NOT a.attisdropped AND c.relkind IN ('r', 'v') AND\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'CONSTRAINT ' || n.nspname || '.' || c.relname || ' ' || con.conname || ' ' || pg_get_constraintdef(con.oid, true)
                FROM pg_constraint con
                JOIN pg_class c ON c.oid = con.conrelid
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'INDEX ' || n.nspname || '.' || t.relname || ' ' || i.relname || ' ' || pg_get_indexdef(i.oid)
                FROM pg_index x
                JOIN pg_class i ON i.oid = x.indexrelid
                JOIN pg_class t ON t.oid = x.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'TRIGGER ' || n.nspname || '.' || c.relname || ' ' || t.tgname || ' ' || pg_get_triggerdef(t.oid, true)
                FROM pg_trigger t
                JOIN pg_class c ON c.oid = t.tgrelid
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE NOT t.tgisinternal AND\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'FUNCTION ' || n.nspname || '.' || p.proname || ' ' || md5(regexp_replace(p.prosrc, '\\s+', ' ', 'g'))
                FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
                WHERE\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'SEQUENCE ' || n.nspname || '.' || c.relname || ' start ' || s.seqstart || ' increment ' || s.seqincrement
                FROM pg_sequence s
                JOIN pg_class c ON c.oid = s.seqrelid
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.objid = c.oid AND d.deptype IN ('a', 'i')) AND\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'COMMENT ' || n.nspname || '.' || c.relname
                       || CASE WHEN d.objsubid > 0 THEN '.' || a.attname ELSE '' END || ' ' || d.description
                FROM pg_description d
                JOIN pg_class c ON c.oid = d.objoid AND d.classoid = 'pg_class'::regclass
                JOIN pg_namespace n ON n.oid = c.relnamespace
                LEFT JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = d.objsubid
                WHERE\s""" + USER_SCHEMA);
        query(connection, lines, """
                SELECT 'SEARCH_PATH ' || array_to_string(s.setconfig, ',')
                FROM pg_db_role_setting s JOIN pg_database db ON db.oid = s.setdatabase
                WHERE db.datname = current_database()""");
        query(connection, lines, """
                SELECT 'SEED subscription_plans ' || concat_ws(' | ', plan_code, plan_name, display_order, is_default_plan,
                       is_publicly_listed, is_active)
                FROM subscription.subscription_plans""");
        query(connection, lines, """
                SELECT 'SEED storage_addons ' || concat_ws(' | ', addon_code, addon_name, extra_bytes, monthly_price, yearly_price,
                       display_order, is_active)
                FROM subscription.storage_addons""");
    }

    /**
     * Runs a query returning one text column and appends every row to {@code lines}.
     *
     * @param connection open connection
     * @param lines      sink
     * @param sql        query
     * @throws SQLException on query errors
     */
    private static void query(Connection connection, List<String> lines, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet rs = statement.executeQuery(sql)) {
            while (rs.next()) {
                lines.add(rs.getString(1));
            }
        }
    }

    /**
     * Database user: {@code DB_USERNAME} or {@code postgres}.
     *
     * @return user name
     */
    static String dbUser() {
        String user = System.getenv("DB_USERNAME");
        return user == null || user.isBlank() ? "postgres" : user;
    }

    /**
     * Database password: {@code DB_PASSWORD}, else the first {@code password:} line of {@code be/config/application.yml}.
     *
     * @return password (empty when not found)
     * @throws IOException when the config file cannot be read
     */
    static String dbPassword() throws IOException {
        String password = System.getenv("DB_PASSWORD");
        if (password != null && !password.isBlank()) {
            return password;
        }
        Path config = Path.of("be", "config", "application.yml");
        if (!Files.exists(config)) {
            config = Path.of("config", "application.yml");
        }
        if (Files.exists(config)) {
            for (String line : Files.readAllLines(config, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.startsWith("password:")) {
                    String value = trimmed.substring("password:".length()).trim();
                    if (value.length() >= 2 && (value.startsWith("\"") || value.startsWith("'"))) {
                        value = value.substring(1, value.length() - 1);
                    }
                    return value;
                }
            }
        }
        return "";
    }
}
