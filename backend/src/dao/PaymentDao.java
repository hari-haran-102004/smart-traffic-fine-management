package dao;

import model.PagedResult;
import model.PaymentReceipt;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access object for payments and receipts. All SQL for payments lives here.
 * Simulated payment insert and fine status update execute strictly in ONE JDBC transaction.
 */
public class PaymentDao {
    private static final String RECEIPT_SELECT = """
            SELECT p.id AS payment_id, p.fine_id, p.receipt_number, p.amount, p.method, p.paid_at,
                   f.challan_number, f.location, f.violation_time, f.due_date, f.status AS fine_status,
                   v.vehicle_number, v.vehicle_type, v.model AS vehicle_model,
                   v.owner_name, v.owner_phone, v.owner_user_id,
                   vt.code AS violation_code, vt.name AS violation_name,
                   f.officer_id, u.full_name AS officer_name, u.badge_number AS officer_badge
            FROM payments p
            JOIN fines f ON f.id = p.fine_id
            JOIN vehicles v ON v.id = f.vehicle_id
            JOIN violation_types vt ON vt.id = f.violation_type_id
            JOIN users u ON u.id = f.officer_id
            """;

    public enum PayOutcome {
        SUCCESS, NOT_FOUND, FORBIDDEN, NOT_PENDING
    }

    public record PayResult(PayOutcome outcome, PaymentReceipt receipt, String currentStatus) {
    }

    private final ConnectionFactory connectionFactory;

    public PaymentDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public PayResult processSimulatedPayment(long fineId, long ownerUserId, String method) throws SQLException {
        try (Connection conn = connectionFactory.openConnection()) {
            conn.setAutoCommit(false);
            try {
                String lockSql = """
                        SELECT f.id, f.amount, f.status, v.owner_user_id
                        FROM fines f
                        JOIN vehicles v ON v.id = f.vehicle_id
                        WHERE f.id = ?
                        FOR UPDATE
                        """;

                BigDecimal lockedAmount;
                String currentStatus;
                Long vehicleOwnerUserId;

                try (PreparedStatement ps = conn.prepareStatement(lockSql)) {
                    ps.setLong(1, fineId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return new PayResult(PayOutcome.NOT_FOUND, null, null);
                        }
                        lockedAmount = rs.getBigDecimal("amount");
                        currentStatus = rs.getString("status");
                        long rawOwner = rs.getLong("owner_user_id");
                        vehicleOwnerUserId = rs.wasNull() ? null : rawOwner;
                    }
                }

                if (vehicleOwnerUserId == null || vehicleOwnerUserId != ownerUserId) {
                    conn.rollback();
                    return new PayResult(PayOutcome.FORBIDDEN, null, currentStatus);
                }
                if (!"PENDING".equals(currentStatus)) {
                    conn.rollback();
                    return new PayResult(PayOutcome.NOT_PENDING, null, currentStatus);
                }

                String receiptNumber = generateReceiptNumber(conn, LocalDate.now().getYear());

                String insertPaymentSql = """
                        INSERT INTO payments (fine_id, receipt_number, amount, method)
                        VALUES (?, ?, ?, ?)
                        """;
                long paymentId;
                try (PreparedStatement ps = conn.prepareStatement(insertPaymentSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setLong(1, fineId);
                    ps.setString(2, receiptNumber);
                    ps.setBigDecimal(3, lockedAmount);
                    ps.setString(4, method);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Failed to retrieve created payment ID.");
                        paymentId = keys.getLong(1);
                    }
                }

                String updateFineSql = "UPDATE fines SET status = 'PAID' WHERE id = ? AND status = 'PENDING'";
                try (PreparedStatement ps = conn.prepareStatement(updateFineSql)) {
                    ps.setLong(1, fineId);
                    if (ps.executeUpdate() != 1) {
                        conn.rollback();
                        return new PayResult(PayOutcome.NOT_PENDING, null, currentStatus);
                    }
                }

                String notifSql = """
                        INSERT INTO notifications (user_id, title, message, type, related_fine_id, is_read)
                        VALUES (?, 'Payment Confirmed', ?, 'PAYMENT', ?, FALSE)
                        """;
                try (PreparedStatement ps = conn.prepareStatement(notifSql)) {
                    ps.setLong(1, ownerUserId);
                    ps.setString(2, "Simulated payment of ₹" + lockedAmount.toPlainString() + " (" + method
                            + ") received. Receipt " + receiptNumber + " is ready to print.");
                    ps.setLong(3, fineId);
                    ps.executeUpdate();
                }

                conn.commit();
                return new PayResult(PayOutcome.SUCCESS, findReceiptByPaymentId(paymentId), "PAID");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public PaymentReceipt findReceiptByPaymentId(long paymentId) throws SQLException {
        String sql = RECEIPT_SELECT + " WHERE p.id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, paymentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public PaymentReceipt findReceiptByFineId(long fineId) throws SQLException {
        String sql = RECEIPT_SELECT + " WHERE p.fine_id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fineId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public PagedResult<PaymentReceipt> listPayments(Long ownerUserId, int page, int pageSize) throws SQLException {
        String where = ownerUserId != null ? " WHERE v.owner_user_id = ?" : "";
        String countSql = """
                SELECT COUNT(*)
                FROM payments p
                JOIN fines f ON f.id = p.fine_id
                JOIN vehicles v ON v.id = f.vehicle_id
                """ + where;
        String listSql = RECEIPT_SELECT + where + " ORDER BY p.paid_at DESC, p.id DESC LIMIT ? OFFSET ?";

        try (Connection conn = connectionFactory.openConnection()) {
            long total;
            try (PreparedStatement ps = conn.prepareStatement(countSql)) {
                if (ownerUserId != null) ps.setLong(1, ownerUserId);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getLong(1) : 0L;
                }
            }

            List<PaymentReceipt> items = new ArrayList<>();
            int offset = (page - 1) * pageSize;
            try (PreparedStatement ps = conn.prepareStatement(listSql)) {
                int idx = 1;
                if (ownerUserId != null) ps.setLong(idx++, ownerUserId);
                ps.setInt(idx++, pageSize);
                ps.setInt(idx, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) items.add(mapRow(rs));
                }
            }
            return new PagedResult<>(items, page, pageSize, total);
        }
    }

    private String generateReceiptNumber(Connection conn, int year) throws SQLException {
        String prefix = "RCP-" + year + "-";
        String sql = """
                SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(receipt_number, '-', -1) AS UNSIGNED)), 0)
                FROM payments
                WHERE receipt_number LIKE ?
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

    private PaymentReceipt mapRow(ResultSet rs) throws SQLException {
        long ownerIdRaw = rs.getLong("owner_user_id");
        Long ownerUserId = rs.wasNull() ? null : ownerIdRaw;
        Timestamp paidAtTs = rs.getTimestamp("paid_at");
        Timestamp vTimeTs = rs.getTimestamp("violation_time");
        Date dueSql = rs.getDate("due_date");

        return new PaymentReceipt(
                rs.getLong("payment_id"),
                rs.getLong("fine_id"),
                rs.getString("receipt_number"),
                rs.getBigDecimal("amount"),
                rs.getString("method"),
                paidAtTs != null ? paidAtTs.toLocalDateTime() : null,
                rs.getString("challan_number"),
                rs.getString("location"),
                vTimeTs != null ? vTimeTs.toLocalDateTime() : null,
                dueSql != null ? dueSql.toLocalDate() : null,
                rs.getString("fine_status"),
                rs.getString("vehicle_number"),
                rs.getString("vehicle_type"),
                rs.getString("vehicle_model"),
                rs.getString("owner_name"),
                rs.getString("owner_phone"),
                ownerUserId,
                rs.getString("violation_code"),
                rs.getString("violation_name"),
                rs.getLong("officer_id"),
                rs.getString("officer_name"),
                rs.getString("officer_badge")
        );
    }
}
