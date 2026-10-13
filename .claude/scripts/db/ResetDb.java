import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

/**
 * Drops and recreates a local EduScrib database (no {@code psql} needed), e.g. after the Flyway baseline changed.
 *
 * <p>Usage (JDK 21 single-file launch, run from the repository root or {@code be/}):
 * <pre>
 * java -cp ~/.m2/repository/org/postgresql/postgresql/42.7.13/postgresql-42.7.13.jar \
 *      .claude/scripts/db/ResetDb.java eduscrib_test
 * java -cp ... .claude/scripts/db/ResetDb.java eduscrib --yes
 * </pre>
 * Only {@code eduscrib_test} and {@code eduscrib} are accepted; the dev database also needs {@code --yes}.
 * Credentials are read like {@code CatalogDump}: {@code DB_USERNAME}/{@code DB_PASSWORD} or {@code be/config/application.yml}.
 */
public class ResetDb {

    /**
     * Entry point.
     *
     * @param args database name and optional {@code --yes}
     * @throws Exception on connection or SQL errors
     */
    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("Usage: ResetDb <eduscrib_test|eduscrib> [--yes]");
            System.exit(2);
        }
        String database = args[0];
        boolean confirmed = args.length > 1 && "--yes".equals(args[1]);
        if (!"eduscrib_test".equals(database) && !"eduscrib".equals(database)) {
            System.err.println("Refusing to reset '" + database + "': only eduscrib_test or eduscrib are allowed");
            System.exit(2);
        }
        if ("eduscrib".equals(database) && !confirmed) {
            System.err.println("Resetting the dev database deletes all its data; re-run with --yes");
            System.exit(2);
        }
        String other = "eduscrib".equals(database) ? "eduscrib_test" : "eduscrib";
        try (Connection connection = maintenanceConnection(other);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
            // template0 also works while this session sits on template1
            statement.execute("CREATE DATABASE " + database + " TEMPLATE template0");
        }
        System.out.println("Database " + database + " dropped and recreated (empty)");
    }

    /**
     * Opens a connection to a database other than the one being reset: {@code postgres}, the other EduScrib
     * database, or {@code template1} (some local installs have no {@code postgres} database).
     *
     * @param otherEduscrib the EduScrib database that is not being reset
     * @return open connection
     * @throws Exception when none of the candidates accepts a connection
     */
    private static Connection maintenanceConnection(String otherEduscrib) throws Exception {
        Exception last = null;
        for (String candidate : new String[] {"postgres", otherEduscrib, "template1"}) {
            try {
                return DriverManager.getConnection("jdbc:postgresql://localhost:5432/" + candidate, dbUser(), dbPassword());
            } catch (java.sql.SQLException e) {
                last = e;
            }
        }
        throw last;
    }

    /**
     * Database user: {@code DB_USERNAME} or {@code postgres}.
     *
     * @return user name
     */
    private static String dbUser() {
        String user = System.getenv("DB_USERNAME");
        return user == null || user.isBlank() ? "postgres" : user;
    }

    /**
     * Database password: {@code DB_PASSWORD}, else the first {@code password:} line of {@code be/config/application.yml}.
     *
     * @return password (empty when not found)
     * @throws IOException when the config file cannot be read
     */
    private static String dbPassword() throws IOException {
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
