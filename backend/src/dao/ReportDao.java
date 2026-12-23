package dao;

import util.JsonUtil;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Data access object for administrative analytics and CSV export queries.
 * All report SQL lives strictly in this DAO.
 */
public class ReportDao {
    private final ConnectionFactory connectionFactory;

    public ReportDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public Map<String, Object> getSummary(LocalDate from, LocalDate to) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Date> params = new ArrayList<>();
        appendDateRange(where, params, "f.violation_time", from, to);

        String sql = """
                SELECT
                    COUNT(*) AS total_fines,
                    COALESCE(SUM(CASE WHEN f.status = 'PAID' THEN 1 ELSE 0 END), 0) AS paid_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PAID' THEN f.amount ELSE 0 END), 0) AS total_collected,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN f.amount ELSE 0 END), 0) AS total_pending,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' AND f.due_date < CURDATE() THEN 1 ELSE 0 END), 0) AS overdue_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' AND f.due_date < CURDATE() THEN f.amount ELSE 0 END), 0) AS total_overdue,
                    COALESCE(SUM(CASE WHEN f.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_count,
                    COALESCE(SUM(CASE WHEN f.status = 'CANCELLED' THEN f.amount ELSE 0 END), 0) AS total_cancelled
                FROM fines f
                """ + where;

        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bindDates(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return JsonUtil.obj(
                        "from", from,
                        "to", to,
                        "totalFines", rs.getLong("total_fines"),
                        "paidCount", rs.getLong("paid_count"),
                        "totalCollected", rs.getBigDecimal("total_collected"),
                        "pendingCount", rs.getLong("pending_count"),
                        "totalPending", rs.getBigDecimal("total_pending"),
                        "overdueCount", rs.getLong("overdue_count"),
                        "totalOverdue", rs.getBigDecimal("total_overdue"),
                        "cancelledCount", rs.getLong("cancelled_count"),
                        "totalCancelled", rs.getBigDecimal("total_cancelled")
                );
            }
        }
    }

    public List<Map<String, Object>> getByViolation(LocalDate from, LocalDate to) throws SQLException {
        StringBuilder joinFilter = new StringBuilder();
        List<Date> params = new ArrayList<>();
        appendDateRange(joinFilter, params, "f.violation_time", from, to);

        String sql = """
                SELECT
                    vt.id AS violation_type_id,
                    vt.code,
                    vt.name,
                    vt.fine_amount AS current_rate,
                    COUNT(f.id) AS total_fines,
                    COALESCE(SUM(CASE WHEN f.status <> 'CANCELLED' THEN f.amount ELSE 0 END), 0) AS total_billed,
                    COALESCE(SUM(CASE WHEN f.status = 'PAID' THEN f.amount ELSE 0 END), 0) AS collected_amount,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN f.amount ELSE 0 END), 0) AS pending_amount,
                    COALESCE(SUM(CASE WHEN f.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_count
                FROM violation_types vt
                LEFT JOIN fines f ON f.violation_type_id = vt.id
                """ + joinFilter + """
                GROUP BY vt.id, vt.code, vt.name, vt.fine_amount
                ORDER BY total_fines DESC, total_billed DESC, vt.name ASC
                """;

        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bindDates(ps, params);
            List<Map<String, Object>> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(JsonUtil.obj(
                            "violationTypeId", rs.getLong("violation_type_id"),
                            "code", rs.getString("code"),
                            "name", rs.getString("name"),
                            "currentRate", rs.getBigDecimal("current_rate"),
                            "totalFines", rs.getLong("total_fines"),
                            "totalBilled", rs.getBigDecimal("total_billed"),
                            "collectedAmount", rs.getBigDecimal("collected_amount"),
                            "pendingAmount", rs.getBigDecimal("pending_amount"),
                            "cancelledCount", rs.getLong("cancelled_count")
                    ));
                }
            }
            return rows;
        }
    }

    public List<Map<String, Object>> getOfficerActivity(LocalDate from, LocalDate to) throws SQLException {
        StringBuilder joinFilter = new StringBuilder();
        List<Date> params = new ArrayList<>();
        appendDateRange(joinFilter, params, "f.violation_time", from, to);

        String sql = """
                SELECT
                    u.id AS officer_id,
                    u.full_name,
                    u.badge_number,
                    u.active,
                    COUNT(f.id) AS total_issued,
                    COALESCE(SUM(CASE WHEN f.status = 'PAID' THEN 1 ELSE 0 END), 0) AS paid_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_count,
                    COALESCE(SUM(CASE WHEN f.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PAID' THEN f.amount ELSE 0 END), 0) AS collected_amount,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN f.amount ELSE 0 END), 0) AS pending_amount
                FROM users u
                LEFT JOIN fines f ON f.officer_id = u.id
                """ + joinFilter + """
                WHERE u.role = 'OFFICER'
                GROUP BY u.id, u.full_name, u.badge_number, u.active
                ORDER BY total_issued DESC, collected_amount DESC, u.full_name ASC
                """;

        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bindDates(ps, params);
            List<Map<String, Object>> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(JsonUtil.obj(
                            "officerId", rs.getLong("officer_id"),
                            "fullName", rs.getString("full_name"),
                            "badgeNumber", rs.getString("badge_number"),
                            "active", rs.getBoolean("active"),
                            "totalIssued", rs.getLong("total_issued"),
                            "paidCount", rs.getLong("paid_count"),
                            "pendingCount", rs.getLong("pending_count"),
                            "cancelledCount", rs.getLong("cancelled_count"),
                            "collectedAmount", rs.getBigDecimal("collected_amount"),
                            "pendingAmount", rs.getBigDecimal("pending_amount")
                    ));
                }
            }
            return rows;
        }
    }

    public List<Map<String, Object>> getRepeatOffenders(LocalDate from, LocalDate to, int minFines) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE f.status <> 'CANCELLED'");
        List<Date> params = new ArrayList<>();
        appendDateRange(where, params, "f.violation_time", from, to);

        String sql = """
                SELECT
                    v.id AS vehicle_id,
                    v.vehicle_number,
                    v.owner_name,
                    v.owner_phone,
                    v.vehicle_type,
                    COUNT(f.id) AS total_fines,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN 1 ELSE 0 END), 0) AS unpaid_count,
                    COALESCE(SUM(f.amount), 0) AS total_amount,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN f.amount ELSE 0 END), 0) AS unpaid_amount
                FROM fines f
                JOIN vehicles v ON v.id = f.vehicle_id
                """ + where + """
                GROUP BY v.id, v.vehicle_number, v.owner_name, v.owner_phone, v.vehicle_type
                HAVING COUNT(f.id) >= ?
                ORDER BY total_fines DESC, unpaid_amount DESC, v.vehicle_number ASC
                """;

        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            int idx = bindDates(ps, params);
            ps.setInt(idx, minFines);
            List<Map<String, Object>> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(JsonUtil.obj(
                            "vehicleId", rs.getLong("vehicle_id"),
                            "vehicleNumber", rs.getString("vehicle_number"),
                            "ownerName", rs.getString("owner_name"),
                            "ownerPhone", rs.getString("owner_phone"),
                            "vehicleType", rs.getString("vehicle_type"),
                            "totalFines", rs.getLong("total_fines"),
                            "unpaidCount", rs.getLong("unpaid_count"),
                            "totalAmount", rs.getBigDecimal("total_amount"),
                            "unpaidAmount", rs.getBigDecimal("unpaid_amount")
                    ));
                }
            }
            return rows;
        }
    }

    public List<List<Object>> getFinesExportRows(LocalDate from, LocalDate to) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Date> params = new ArrayList<>();
        appendDateRange(where, params, "f.violation_time", from, to);

        String sql = """
                SELECT f.challan_number, v.vehicle_number, v.owner_name, v.owner_phone,
                       vt.code AS violation_code, vt.name AS violation_name,
                       u.full_name AS officer_name, u.badge_number,
                       f.amount, f.location, f.violation_time, f.due_date,
                       f.status, f.cancel_reason, p.receipt_number, p.method, p.paid_at
                FROM fines f
                JOIN vehicles v ON v.id = f.vehicle_id
                JOIN violation_types vt ON vt.id = f.violation_type_id
                JOIN users u ON u.id = f.officer_id
                LEFT JOIN payments p ON p.fine_id = f.id
                """ + where + " ORDER BY f.violation_time DESC, f.id DESC";

        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bindDates(ps, params);
            List<List<Object>> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp vt = rs.getTimestamp("violation_time");
                    Date due = rs.getDate("due_date");
                    Timestamp paid = rs.getTimestamp("paid_at");
                    BigDecimal amount = rs.getBigDecimal("amount");
                    List<Object> row = new ArrayList<>();
                    row.add(rs.getString("challan_number"));
                    row.add(rs.getString("vehicle_number"));
                    row.add(rs.getString("owner_name"));
                    row.add(rs.getString("owner_phone"));
                    row.add(rs.getString("violation_code"));
                    row.add(rs.getString("violation_name"));
                    row.add(rs.getString("officer_name"));
                    row.add(rs.getString("badge_number"));
                    row.add(amount != null ? amount.toPlainString() : "0.00");
                    row.add(rs.getString("location"));
                    row.add(vt != null ? vt.toLocalDateTime().toString() : "");
                    row.add(due != null ? due.toLocalDate().toString() : "");
                    row.add(rs.getString("status"));
                    row.add(rs.getString("cancel_reason"));
                    row.add(rs.getString("receipt_number"));
                    row.add(rs.getString("method"));
                    row.add(paid != null ? paid.toLocalDateTime().toString() : "");
                    rows.add(row);
                }
            }
            return rows;
        }
    }

    private void appendDateRange(StringBuilder sb, List<Date> params, String column, LocalDate from, LocalDate to) {
        if (from != null) {
            sb.append(" AND DATE(").append(column).append(") >= ?");
            params.add(Date.valueOf(from));
        }
        if (to != null) {
            sb.append(" AND DATE(").append(column).append(") <= ?");
            params.add(Date.valueOf(to));
        }
    }

    private int bindDates(PreparedStatement ps, List<Date> params) throws SQLException {
        int idx = 1;
        for (Date d : params) {
            ps.setDate(idx++, d);
        }
        return idx;
    }
}
