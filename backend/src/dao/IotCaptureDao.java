package dao;

import model.IotCapture;
import model.PagedResult;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access object for iot_captures. All SQL for captures lives here.
 */
public class IotCaptureDao {
    private static final String BASE_SELECT = """
            SELECT c.id, c.device_id, d.name AS device_name, d.location AS device_location,
                   c.violation_code, c.violation_type_id, vt.name AS violation_name,
                   vt.fine_amount AS current_fine_amount, c.image_path, c.image_mime,
                   c.image_sha256, c.image_size_bytes, c.captured_at, c.ocr_raw_text,
                   c.ocr_plate, c.ocr_status, c.reviewed_plate, c.status,
                   c.reviewed_by, u.full_name AS reviewer_name, c.reviewed_at,
                   c.review_note, c.fine_id, f.challan_number, c.created_at
            FROM iot_captures c
            JOIN iot_devices d ON d.id = c.device_id
            LEFT JOIN violation_types vt ON vt.id = c.violation_type_id
            LEFT JOIN users u ON u.id = c.reviewed_by
            LEFT JOIN fines f ON f.id = c.fine_id
            """;

    private final ConnectionFactory connectionFactory;

    public IotCaptureDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public boolean existsDuplicateBySha256(long deviceId, String sha256) throws SQLException {
        String sql = "SELECT 1 FROM iot_captures WHERE device_id = ? AND image_sha256 = ? LIMIT 1";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, deviceId);
            ps.setString(2, sha256);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public IotCapture create(long deviceId, String violationCode, Long violationTypeId,
                             String imagePath, String imageMime, String imageSha256,
                             long imageSizeBytes, LocalDateTime capturedAt,
                             String ocrRawText, String ocrPlate, String ocrStatus) throws SQLException {
        String sql = """
                INSERT INTO iot_captures (device_id, violation_code, violation_type_id, image_path,
                                          image_mime, image_sha256, image_size_bytes, captured_at,
                                          ocr_raw_text, ocr_plate, ocr_status, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, deviceId);
            ps.setString(2, violationCode);
            if (violationTypeId == null) ps.setNull(3, Types.BIGINT);
            else ps.setLong(3, violationTypeId);
            ps.setString(4, imagePath);
            ps.setString(5, imageMime);
            ps.setString(6, imageSha256);
            ps.setLong(7, imageSizeBytes);
            ps.setTimestamp(8, Timestamp.valueOf(capturedAt));
            if (ocrRawText == null) ps.setNull(9, Types.VARCHAR);
            else ps.setString(9, ocrRawText);
            if (ocrPlate == null) ps.setNull(10, Types.VARCHAR);
            else ps.setString(10, ocrPlate);
            ps.setString(11, ocrStatus);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Failed to retrieve created capture ID.");
                return findById(keys.getLong(1));
            }
        }
    }

    public IotCapture findById(long id) throws SQLException {
        String sql = BASE_SELECT + " WHERE c.id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public PagedResult<IotCapture> list(String status, Long deviceId, String search, int page, int pageSize)
            throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            where.append(" AND c.status = ?");
            params.add(status.trim().toUpperCase());
        }
        if (deviceId != null) {
            where.append(" AND c.device_id = ?");
            params.add(deviceId);
        }
        if (search != null && !search.isBlank()) {
            String pattern = "%" + search.trim() + "%";
            where.append(" AND (d.name LIKE ? OR d.location LIKE ? OR c.violation_code LIKE ? OR COALESCE(c.ocr_plate, '') LIKE ? OR COALESCE(c.reviewed_plate, '') LIKE ?)");
            for (int i = 0; i < 5; i++) params.add(pattern);
        }

        String countSql = """
                SELECT COUNT(*)
                FROM iot_captures c
                JOIN iot_devices d ON d.id = c.device_id
                """ + where;
        String listSql = BASE_SELECT + where + " ORDER BY c.created_at DESC, c.id DESC LIMIT ? OFFSET ?";

        try (Connection conn = connectionFactory.openConnection()) {
            long total;
            try (PreparedStatement ps = conn.prepareStatement(countSql)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getLong(1) : 0L;
                }
            }

            List<IotCapture> items = new ArrayList<>();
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

    public boolean isLinkedOwnerOfCapture(long captureId, long ownerUserId) throws SQLException {
        String sql = """
                SELECT 1
                FROM iot_captures c
                JOIN fines f ON f.id = c.fine_id
                JOIN vehicles v ON v.id = f.vehicle_id
                WHERE c.id = ? AND v.owner_user_id = ?
                LIMIT 1
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, captureId);
            ps.setLong(2, ownerUserId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void updateOcrResult(long id, String rawText, String plate, String ocrStatus) throws SQLException {
        String sql = "UPDATE iot_captures SET ocr_raw_text = ?, ocr_plate = ?, ocr_status = ? WHERE id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (rawText == null) ps.setNull(1, Types.VARCHAR);
            else ps.setString(1, rawText);
            if (plate == null) ps.setNull(2, Types.VARCHAR);
            else ps.setString(2, plate);
            ps.setString(3, ocrStatus);
            ps.setLong(4, id);
            ps.executeUpdate();
        }
    }

    public enum ApproveOutcome {
        APPROVED, CAPTURE_NOT_FOUND, ALREADY_REVIEWED, VEHICLE_NOT_FOUND, VIOLATION_INVALID
    }

    public record ApproveResult(ApproveOutcome outcome, IotCapture capture, Long fineId, String challanNumber, String currentStatus) {
    }

    public ApproveResult approveAndCreateFine(long captureId, long reviewerId, String normalizedPlate,
                                              long violationTypeId, String locationOverride, String reviewNote)
            throws SQLException {
        try (Connection conn = connectionFactory.openConnection()) {
            conn.setAutoCommit(false);
            try {
                // 1. Lock capture row
                String lockCaptureSql = """
                        SELECT c.id, c.status, c.captured_at, d.location AS device_location
                        FROM iot_captures c
                        JOIN iot_devices d ON d.id = c.device_id
                        WHERE c.id = ?
                        FOR UPDATE
                        """;
                String currentStatus;
                LocalDateTime capturedAt;
                String deviceLocation;
                try (PreparedStatement ps = conn.prepareStatement(lockCaptureSql)) {
                    ps.setLong(1, captureId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return new ApproveResult(ApproveOutcome.CAPTURE_NOT_FOUND, null, null, null, null);
                        }
                        currentStatus = rs.getString("status");
                        capturedAt = rs.getTimestamp("captured_at").toLocalDateTime();
                        deviceLocation = rs.getString("device_location");
                    }
                }
                if (!"PENDING".equals(currentStatus)) {
                    conn.rollback();
                    return new ApproveResult(ApproveOutcome.ALREADY_REVIEWED, null, null, null, currentStatus);
                }

                // 2. Lookup vehicle by confirmed plate
                long vehicleId;
                Long ownerUserId;
                try (PreparedStatement ps = conn.prepareStatement("SELECT id, owner_user_id FROM vehicles WHERE vehicle_number = ?")) {
                    ps.setString(1, normalizedPlate);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return new ApproveResult(ApproveOutcome.VEHICLE_NOT_FOUND, null, null, null, null);
                        }
                        vehicleId = rs.getLong("id");
                        long rawOwner = rs.getLong("owner_user_id");
                        ownerUserId = rs.wasNull() ? null : rawOwner;
                    }
                }

                // 3. Read authoritative violation fee from violation_types
                BigDecimal amount;
                String violationName;
                try (PreparedStatement ps = conn.prepareStatement("SELECT name, fine_amount, active FROM violation_types WHERE id = ?")) {
                    ps.setLong(1, violationTypeId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next() || !rs.getBoolean("active")) {
                            conn.rollback();
                            return new ApproveResult(ApproveOutcome.VIOLATION_INVALID, null, null, null, null);
                        }
                        violationName = rs.getString("name");
                        amount = rs.getBigDecimal("fine_amount");
                    }
                }

                // 4. Generate unique challan number & insert fine
                String challanNumber = generateChallanNumber(conn, LocalDate.now().getYear());
                LocalDate dueDate = LocalDate.now().plusDays(30);
                String finalLocation = (locationOverride != null && !locationOverride.isBlank())
                        ? locationOverride.trim()
                        : deviceLocation;

                long fineId;
                String insertFineSql = """
                        INSERT INTO fines (challan_number, vehicle_id, violation_type_id, officer_id,
                                           amount, location, violation_time, due_date, status, cancel_reason, capture_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', NULL, ?)
                        """;
                try (PreparedStatement ps = conn.prepareStatement(insertFineSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, challanNumber);
                    ps.setLong(2, vehicleId);
                    ps.setLong(3, violationTypeId);
                    ps.setLong(4, reviewerId);
                    ps.setBigDecimal(5, amount);
                    ps.setString(6, finalLocation);
                    ps.setTimestamp(7, Timestamp.valueOf(capturedAt));
                    ps.setDate(8, Date.valueOf(dueDate));
                    ps.setLong(9, captureId);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Failed to retrieve created fine ID.");
                        fineId = keys.getLong(1);
                    }
                }

                // 5. Mark capture APPROVED
                String updateCapSql = """
                        UPDATE iot_captures
                        SET status = 'APPROVED', reviewed_plate = ?, violation_type_id = ?,
                            reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP, review_note = ?, fine_id = ?
                        WHERE id = ? AND status = 'PENDING'
                        """;
                try (PreparedStatement ps = conn.prepareStatement(updateCapSql)) {
                    ps.setString(1, normalizedPlate);
                    ps.setLong(2, violationTypeId);
                    ps.setLong(3, reviewerId);
                    if (reviewNote == null || reviewNote.isBlank()) ps.setNull(4, Types.VARCHAR);
                    else ps.setString(4, reviewNote.trim());
                    ps.setLong(5, fineId);
                    ps.setLong(6, captureId);
                    ps.executeUpdate();
                }

                // 6. Notify linked owner in-app inside the same transaction
                if (ownerUserId != null) {
                    String notifSql = """
                            INSERT INTO notifications (user_id, title, message, type, related_fine_id, is_read)
                            VALUES (?, ?, ?, 'FINE_ISSUED', ?, FALSE)
                            """;
                    try (PreparedStatement ps = conn.prepareStatement(notifSql)) {
                        ps.setLong(1, ownerUserId);
                        ps.setString(2, "New Traffic Fine Issued");
                        ps.setString(3, "Challan " + challanNumber + " for " + normalizedPlate + " (" + violationName
                                + ") — ₹" + amount.toPlainString() + " due by " + dueDate + ". Evidence photo attached.");
                        ps.setLong(4, fineId);
                        ps.executeUpdate();
                    }
                }

                conn.commit();
                return new ApproveResult(ApproveOutcome.APPROVED, findById(captureId), fineId, challanNumber, "APPROVED");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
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

    public boolean rejectCapture(long id, long reviewerId, String note) throws SQLException {
        String sql = """
                UPDATE iot_captures
                SET status = 'REJECTED', reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP, review_note = ?
                WHERE id = ? AND status = 'PENDING'
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, reviewerId);
            if (note == null || note.isBlank()) ps.setNull(2, Types.VARCHAR);
            else ps.setString(2, note.trim());
            ps.setLong(3, id);
            return ps.executeUpdate() > 0;
        }
    }

    private int bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
        int idx = 1;
        for (Object p : params) {
            if (p instanceof Long l) ps.setLong(idx++, l);
            else ps.setString(idx++, String.valueOf(p));
        }
        return idx;
    }

    private IotCapture mapRow(ResultSet rs) throws SQLException {
        long vtIdRaw = rs.getLong("violation_type_id");
        Long vtId = rs.wasNull() ? null : vtIdRaw;
        long revByRaw = rs.getLong("reviewed_by");
        Long revBy = rs.wasNull() ? null : revByRaw;
        long fineIdRaw = rs.getLong("fine_id");
        Long fineId = rs.wasNull() ? null : fineIdRaw;
        Timestamp capTs = rs.getTimestamp("captured_at");
        Timestamp revTs = rs.getTimestamp("reviewed_at");
        Timestamp creTs = rs.getTimestamp("created_at");

        return new IotCapture(
                rs.getLong("id"),
                rs.getLong("device_id"),
                rs.getString("device_name"),
                rs.getString("device_location"),
                rs.getString("violation_code"),
                vtId,
                rs.getString("violation_name"),
                rs.getBigDecimal("current_fine_amount"),
                rs.getString("image_path"),
                rs.getString("image_mime"),
                rs.getString("image_sha256"),
                rs.getLong("image_size_bytes"),
                capTs != null ? capTs.toLocalDateTime() : null,
                rs.getString("ocr_raw_text"),
                rs.getString("ocr_plate"),
                rs.getString("ocr_status"),
                rs.getString("reviewed_plate"),
                rs.getString("status"),
                revBy,
                rs.getString("reviewer_name"),
                revTs != null ? revTs.toLocalDateTime() : null,
                rs.getString("review_note"),
                fineId,
                rs.getString("challan_number"),
                creTs != null ? creTs.toLocalDateTime() : null
        );
    }
}
