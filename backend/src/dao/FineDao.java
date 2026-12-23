package dao;

import model.Fine;
import model.PagedResult;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Data access object for fines (challans). All SQL for fines lives here.
 */
public class FineDao {
    private static final String BASE_SELECT = """
            SELECT f.id, f.challan_number, f.vehicle_id, v.vehicle_number, v.owner_name, v.owner_phone,
                   v.owner_user_id, v.vehicle_type, f.violation_type_id, vt.code AS violation_code,
                   vt.name AS violation_name, f.officer_id, u.full_name AS officer_name,
                   u.badge_number AS officer_badge, f.amount, f.location, f.violation_time,
                   f.due_date, f.status, f.cancel_reason, f.created_at,
                   f.capture_id, p.id AS payment_id, p.receipt_number
            FROM fines f
            JOIN vehicles v ON v.id = f.vehicle_id
            JOIN violation_types vt ON vt.id = f.violation_type_id
            JOIN users u ON u.id = f.officer_id
            LEFT JOIN payments p ON p.fine_id = f.id
            """;

    public record FineFilter(
            String search,
            String status,
            boolean overdueOnly,
            LocalDate fromDate,
            LocalDate toDate,
            Long violationTypeId,
            Long officerId,
            Long ownerUserId,
            Long vehicleId
    ) {
    }

    private final ConnectionFactory connectionFactory;

    public FineDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public boolean existsActiveDuplicate(long vehicleId, long violationTypeId, LocalDateTime violationTime)
            throws SQLException {
        String sql = """
                SELECT 1 FROM fines
                WHERE vehicle_id = ? AND violation_type_id = ? AND violation_time = ?
                  AND status <> 'CANCELLED'
                LIMIT 1
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, vehicleId);
            ps.setLong(2, violationTypeId);
            ps.setTimestamp(3, Timestamp.valueOf(violationTime));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public Fine createFine(long vehicleId, long violationTypeId, long officerId, BigDecimal amount,
                           String location, LocalDateTime violationTime, LocalDate dueDate) throws SQLException {
        try (Connection conn = connectionFactory.openConnection()) {
            conn.setAutoCommit(false);
            try {
                // Re-check duplicate inside the transaction
                String dupSql = """
                        SELECT 1 FROM fines
                        WHERE vehicle_id = ? AND violation_type_id = ? AND violation_time = ?
                          AND status <> 'CANCELLED'
                        LIMIT 1 FOR UPDATE
                        """;
                try (PreparedStatement ps = conn.prepareStatement(dupSql)) {
                    ps.setLong(1, vehicleId);
                    ps.setLong(2, violationTypeId);
                    ps.setTimestamp(3, Timestamp.valueOf(violationTime));
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            conn.rollback();
                            return null; // signals duplicate conflict
                        }
                    }
                }

                String challanNumber = generateChallanNumber(conn, LocalDate.now().getYear());
                String insertSql = """
                        INSERT INTO fines (challan_number, vehicle_id, violation_type_id, officer_id,
                                           amount, location, violation_time, due_date, status, cancel_reason)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', NULL)
                        """;
                long createdId;
                try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, challanNumber);
                    ps.setLong(2, vehicleId);
                    ps.setLong(3, violationTypeId);
                    ps.setLong(4, officerId);
                    ps.setBigDecimal(5, amount);
                    ps.setString(6, location);
                    ps.setTimestamp(7, Timestamp.valueOf(violationTime));
                    ps.setDate(8, Date.valueOf(dueDate));
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Failed to retrieve created fine ID.");
                        createdId = keys.getLong(1);
                    }
                }
                conn.commit();
                return findById(createdId);
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public Fine findById(long id) throws SQLException {
        String sql = BASE_SELECT + " WHERE f.id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public PagedResult<Fine> listFines(FineFilter filter, int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        appendFilterClauses(filter, where, params);

        String countSql = """
                SELECT COUNT(*)
                FROM fines f
                JOIN vehicles v ON v.id = f.vehicle_id
                JOIN violation_types vt ON vt.id = f.violation_type_id
                JOIN users u ON u.id = f.officer_id
                """ + where;

        String listSql = BASE_SELECT + where + " ORDER BY f.created_at DESC, f.id DESC LIMIT ? OFFSET ?";

        try (Connection conn = connectionFactory.openConnection()) {
            long total;
            try (PreparedStatement ps = conn.prepareStatement(countSql)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getLong(1) : 0L;
                }
            }

            List<Fine> items = new ArrayList<>();
            int offset = (page - 1) * pageSize;
            try (PreparedStatement ps = conn.prepareStatement(listSql)) {
                int idx = bindParams(ps, params);
                ps.setInt(idx++, pageSize);
                ps.setInt(idx, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) items.add(mapRow(rs));
                }
            }
            return new PagedResult<>(items, page, pageSize, total);
        }
    }

    public boolean cancelPendingFine(long id, String reason) throws SQLException {
        String sql = """
                UPDATE fines
                SET status = 'CANCELLED', cancel_reason = ?
                WHERE id = ? AND status = 'PENDING'
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, reason);
            ps.setLong(2, id);
            return ps.executeUpdate() > 0;
        }
    }

    public Map<String, Object> getSummary(Long officerId, Long ownerUserId) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (officerId != null) {
            where.append(" AND f.officer_id = ?");
            params.add(officerId);
        }
        if (ownerUserId != null) {
            where.append(" AND v.owner_user_id = ?");
            params.add(ownerUserId);
        }

        String sql = """
                SELECT
                    COUNT(*) AS total_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' THEN f.amount ELSE 0 END), 0) AS pending_amount,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' AND f.due_date < CURDATE() THEN 1 ELSE 0 END), 0) AS overdue_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PENDING' AND f.due_date < CURDATE() THEN f.amount ELSE 0 END), 0) AS overdue_amount,
                    COALESCE(SUM(CASE WHEN f.status = 'PAID' THEN 1 ELSE 0 END), 0) AS paid_count,
                    COALESCE(SUM(CASE WHEN f.status = 'PAID' THEN f.amount ELSE 0 END), 0) AS paid_amount,
                    COALESCE(SUM(CASE WHEN f.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_count
                FROM fines f
                JOIN vehicles v ON v.id = f.vehicle_id
                """ + where;

        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            bindParams(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return Fine.summaryMap(
                        rs.getLong("total_count"),
                        rs.getLong("pending_count"),
                        rs.getBigDecimal("pending_amount"),
                        rs.getLong("overdue_count"),
                        rs.getBigDecimal("overdue_amount"),
                        rs.getLong("paid_count"),
                        rs.getBigDecimal("paid_amount"),
                        rs.getLong("cancelled_count")
                );
            }
        }
    }

    private String generateChallanNumber(Connection conn, int year) throws SQLException {
        String prefix = "CHL-" + year + "-";
        String sql = """
                SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(challan_number, '-', -1) AS UNSIGNED)), 0)
                FROM fines
                WHERE challan_number LIKE ?
                FOR UPDATE
                """;
        long nextSeq = 1;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, prefix + "%");
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) nextSeq = rs.getLong(1) + 1;
            }
        }
        return String.format("%s%05d", prefix, nextSeq);
    }

    private void appendFilterClauses(FineFilter filter, StringBuilder where, List<Object> params) {
        if (filter.search() != null && !filter.search().isBlank()) {
            String pattern = "%" + filter.search().trim() + "%";
            where.append("""
                     AND (f.challan_number LIKE ? OR v.vehicle_number LIKE ? OR v.owner_name LIKE ?
                          OR f.location LIKE ? OR vt.name LIKE ? OR u.full_name LIKE ?)
                    """);
            for (int i = 0; i < 6; i++) params.add(pattern);
        }
        if (filter.status() != null && !filter.status().isBlank()) {
            where.append(" AND f.status = ?");
            params.add(filter.status());
        }
        if (filter.overdueOnly()) {
            where.append(" AND f.status = 'PENDING' AND f.due_date < CURDATE()");
        }
        if (filter.fromDate() != null) {
            where.append(" AND DATE(f.violation_time) >= ?");
            params.add(Date.valueOf(filter.fromDate()));
        }
        if (filter.toDate() != null) {
            where.append(" AND DATE(f.violation_time) <= ?");
            params.add(Date.valueOf(filter.toDate()));
        }
        if (filter.violationTypeId() != null) {
            where.append(" AND f.violation_type_id = ?");
            params.add(filter.violationTypeId());
        }
        if (filter.officerId() != null) {
            where.append(" AND f.officer_id = ?");
            params.add(filter.officerId());
        }
        if (filter.ownerUserId() != null) {
            where.append(" AND v.owner_user_id = ?");
            params.add(filter.ownerUserId());
        }
        if (filter.vehicleId() != null) {
            where.append(" AND f.vehicle_id = ?");
            params.add(filter.vehicleId());
        }
    }

    private int bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
        int idx = 1;
        for (Object p : params) {
            if (p instanceof Long l) {
                ps.setLong(idx++, l);
            } else if (p instanceof Date d) {
                ps.setDate(idx++, d);
            } else {
                ps.setString(idx++, String.valueOf(p));
            }
        }
        return idx;
    }

    private Fine mapRow(ResultSet rs) throws SQLException {
        long ownerUserIdRaw = rs.getLong("owner_user_id");
        Long ownerUserId = rs.wasNull() ? null : ownerUserIdRaw;
        long paymentIdRaw = rs.getLong("payment_id");
        Long paymentId = rs.wasNull() ? null : paymentIdRaw;
        long captureIdRaw = rs.getLong("capture_id");
        Long captureId = rs.wasNull() ? null : captureIdRaw;
        Timestamp vTimeTs = rs.getTimestamp("violation_time");
        Date dueDateSql = rs.getDate("due_date");
        Timestamp createdTs = rs.getTimestamp("created_at");

        return new Fine(
                rs.getLong("id"),
                rs.getString("challan_number"),
                rs.getLong("vehicle_id"),
                rs.getString("vehicle_number"),
                rs.getString("owner_name"),
                rs.getString("owner_phone"),
                ownerUserId,
                rs.getString("vehicle_type"),
                rs.getLong("violation_type_id"),
                rs.getString("violation_code"),
                rs.getString("violation_name"),
                rs.getLong("officer_id"),
                rs.getString("officer_name"),
                rs.getString("officer_badge"),
                rs.getBigDecimal("amount"),
                rs.getString("location"),
                vTimeTs != null ? vTimeTs.toLocalDateTime() : null,
                dueDateSql != null ? dueDateSql.toLocalDate() : null,
                rs.getString("status"),
                rs.getString("cancel_reason"),
                createdTs != null ? createdTs.toLocalDateTime() : null,
                paymentId,
                rs.getString("receipt_number"),
                captureId
        );
    }
}
