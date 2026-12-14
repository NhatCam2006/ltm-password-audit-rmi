package coordinator;

import common.Protocol;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class AuditDAO {

    public boolean authenticateWorker(String username, String password) throws SQLException {
        String sql = "SELECT password_hash, salt FROM users WHERE username = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                String storedHash = rs.getString("password_hash");
                String salt = rs.getString("salt");
                return storedHash.equals(Protocol.hashWithSalt(password, salt));
            }
        }
    }

    public void insertJob(String jobId, String targetHash, int iterations, boolean runAllMode) throws SQLException {
        String sql = "INSERT INTO audit_jobs (job_id, target_hash, hash_iterations, run_all_mode, status) VALUES (?, ?, ?, ?, 'RUNNING')";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, jobId);
            ps.setString(2, targetHash);
            ps.setInt(3, iterations);
            ps.setBoolean(4, runAllMode);
            ps.executeUpdate();
        }
    }

    public void updateJobResult(String jobId, String status, String foundPassword,
                                String winningStrategy, String winningWorkerId, long totalDurationMs) throws SQLException {
        String sql = """
            UPDATE audit_jobs
            SET status = ?, found_password = ?, winning_strategy = ?, winning_worker_id = ?, total_duration_ms = ?
            WHERE job_id = ?
        """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, foundPassword);
            ps.setString(3, winningStrategy);
            ps.setString(4, winningWorkerId);
            ps.setLong(5, totalDurationMs);
            ps.setString(6, jobId);
            ps.executeUpdate();
        }
    }

    public void insertStrategyRun(String jobId, String strategyName, String workerId, int attemptNo,
                                  String status, long attemptsCount, long durationMs, double speedHps) throws SQLException {
        String sql = """
            INSERT INTO strategy_runs (job_id, strategy_name, worker_id, attempt_no, status, attempts_count, duration_ms, speed_hps)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, jobId);
            ps.setString(2, strategyName);
            ps.setString(3, workerId);
            ps.setInt(4, attemptNo);
            ps.setString(5, status);
            ps.setLong(6, attemptsCount);
            ps.setLong(7, durationMs);
            ps.setDouble(8, speedHps);
            ps.executeUpdate();
        }
    }

    public List<Object[]> getStrategyRankings() throws SQLException {
        String sql = """
            SELECT strategy_name,
                   SUM(CASE WHEN status = 'FOUND' THEN 1 ELSE 0 END) AS wins,
                   COUNT(*) AS total_runs,
                   ROUND(100.0 * SUM(CASE WHEN status = 'FOUND' THEN 1 ELSE 0 END) / GREATEST(COUNT(*), 1), 1) AS win_rate,
                   ROUND(AVG(CASE WHEN status = 'FOUND' THEN duration_ms END), 0) AS avg_win_ms,
                   ROUND(AVG(speed_hps)::numeric, 0) AS avg_speed
            FROM strategy_runs
            WHERE status IN ('FOUND', 'EXHAUSTED', 'ABORTED')
            GROUP BY strategy_name
            ORDER BY wins DESC, avg_win_ms ASC NULLS LAST, avg_speed DESC
        """;
        List<Object[]> rows = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            int rank = 1;
            while (rs.next()) {
                long avgMs = rs.getLong("avg_win_ms");
                rows.add(new Object[]{
                    rank++,
                    rs.getString("strategy_name"),
                    rs.getLong("wins"),
                    rs.getLong("total_runs"),
                    rs.getDouble("win_rate") + "%",
                    rs.wasNull() ? "-" : avgMs,
                    rs.getLong("avg_speed")
                });
            }
        }
        return rows;
    }

    public List<Object[]> getRecentJobs(int limit) throws SQLException {
        String sql = """
            SELECT job_id, status, COALESCE(found_password, '-') AS found_password,
                   COALESCE(winning_strategy, '-') AS winning_strategy,
                   COALESCE(winning_worker_id, '-') AS winning_worker_id,
                   hash_iterations, total_duration_ms, created_at
            FROM audit_jobs
            ORDER BY created_at DESC
            LIMIT ?
        """;
        List<Object[]> rows = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Object[]{
                        rs.getString("job_id"),
                        rs.getString("status"),
                        rs.getString("found_password"),
                        rs.getString("winning_strategy"),
                        rs.getString("winning_worker_id"),
                        rs.getInt("hash_iterations"),
                        rs.getLong("total_duration_ms"),
                        rs.getTimestamp("created_at")
                    });
                }
            }
        }
        return rows;
    }
}
