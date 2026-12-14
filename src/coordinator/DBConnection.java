package coordinator;

import common.Protocol;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

public final class DBConnection {
    private static String dbUrl = "jdbc:postgresql://localhost:5432/password_audit_db";
    private static String dbUser = "postgres";
    private static String dbPassword = "123";
    private static boolean initialized = false;

    static {
        loadConfig();
    }

    private DBConnection() {}

    private static void loadConfig() {
        Properties props = new Properties();
        File local = new File("db.properties");
        if (local.exists()) {
            try (InputStream in = new FileInputStream(local)) {
                props.load(in);
            } catch (Exception e) {
                System.err.println("Loi doc ./db.properties: " + e.getMessage());
            }
        } else {
            try (InputStream in = DBConnection.class.getClassLoader().getResourceAsStream("db.properties")) {
                if (in != null) props.load(in);
            } catch (Exception e) {
                System.err.println("Loi doc classpath db.properties: " + e.getMessage());
            }
        }
        dbUrl = props.getProperty("db.url", dbUrl).trim();
        dbUser = props.getProperty("db.user", dbUser).trim();
        dbPassword = props.getProperty("db.password", dbPassword).trim();
    }

    public static String getDbUrl() { return dbUrl; }

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(dbUrl, dbUser, dbPassword);
    }

    public static synchronized void ensureDatabaseAndSchema() throws SQLException {
        if (initialized) return;
        ensureDatabaseExists();
        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            st.execute("""
                CREATE TABLE IF NOT EXISTS users (
                    id SERIAL PRIMARY KEY,
                    username VARCHAR(50) UNIQUE NOT NULL,
                    password_hash VARCHAR(64) NOT NULL,
                    salt VARCHAR(32) NOT NULL,
                    display_name VARCHAR(100),
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
            """);
            st.execute("""
                CREATE TABLE IF NOT EXISTS audit_jobs (
                    job_id VARCHAR(64) PRIMARY KEY,
                    target_hash VARCHAR(64) NOT NULL,
                    hash_iterations INT NOT NULL,
                    run_all_mode BOOLEAN DEFAULT FALSE,
                    status VARCHAR(32) NOT NULL,
                    found_password VARCHAR(255),
                    winning_strategy VARCHAR(64),
                    winning_worker_id VARCHAR(64),
                    total_duration_ms BIGINT DEFAULT 0,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
            """);
            st.execute("""
                CREATE TABLE IF NOT EXISTS strategy_runs (
                    id SERIAL PRIMARY KEY,
                    job_id VARCHAR(64) REFERENCES audit_jobs(job_id) ON DELETE CASCADE,
                    strategy_name VARCHAR(64) NOT NULL,
                    worker_id VARCHAR(64),
                    attempt_no INT NOT NULL DEFAULT 1,
                    status VARCHAR(32) NOT NULL,
                    attempts_count BIGINT DEFAULT 0,
                    duration_ms BIGINT DEFAULT 0,
                    speed_hps DOUBLE PRECISION DEFAULT 0,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
            """);

            String upsertSql = """
                INSERT INTO users (username, password_hash, salt, display_name)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (username) DO NOTHING
            """;
            try (PreparedStatement ps = conn.prepareStatement(upsertSql)) {
                for (int i = 1; i <= 5; i++) {
                    String user = "worker" + i;
                    String salt = "salt_w" + i;
                    String hash = Protocol.hashWithSalt("123", salt);
                    ps.setString(1, user);
                    ps.setString(2, hash);
                    ps.setString(3, salt);
                    ps.setString(4, "May phu " + i);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
        initialized = true;
    }

    private static void ensureDatabaseExists() throws SQLException {
        int lastSlash = dbUrl.lastIndexOf('/');
        if (lastSlash < 0) return;
        String dbName = dbUrl.substring(lastSlash + 1);
        int qIdx = dbName.indexOf('?');
        if (qIdx >= 0) dbName = dbName.substring(0, qIdx);
        String adminUrl = dbUrl.substring(0, lastSlash + 1) + "postgres";

        try (Connection conn = DriverManager.getConnection(adminUrl, dbUser, dbPassword);
             PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            ps.setString(1, dbName);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    try (Statement st = conn.createStatement()) {
                        st.executeUpdate("CREATE DATABASE \"" + dbName.replace("\"", "") + "\"");
                    }
                }
            }
        }
    }
}
