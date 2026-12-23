package dao;

import util.JsonUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Data access object for in-app notifications. All SQL for notifications lives here.
 */
public class NotificationDao {
    private final ConnectionFactory connectionFactory;

    public NotificationDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public List<Map<String, Object>> listForUser(long userId, int limit) throws SQLException {
        String sql = """
                SELECT id, title, message, type, related_fine_id, is_read, created_at
                FROM notifications
                WHERE user_id = ?
                ORDER BY created_at DESC, id DESC
                LIMIT ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setInt(2, limit);
            List<Map<String, Object>> items = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long fineIdRaw = rs.getLong("related_fine_id");
                    Long fineId = rs.wasNull() ? null : fineIdRaw;
                    Timestamp ts = rs.getTimestamp("created_at");
                    items.add(JsonUtil.obj(
                            "id", rs.getLong("id"),
                            "title", rs.getString("title"),
                            "message", rs.getString("message"),
                            "type", rs.getString("type"),
                            "relatedFineId", fineId,
                            "isRead", rs.getBoolean("is_read"),
                            "createdAt", ts != null ? ts.toLocalDateTime() : null
                    ));
                }
            }
            return items;
        }
    }

    public long countUnreadForUser(long userId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = FALSE";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    public boolean markRead(long notificationId, long userId) throws SQLException {
        String sql = "UPDATE notifications SET is_read = TRUE WHERE id = ? AND user_id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, notificationId);
            ps.setLong(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    public int markAllRead(long userId) throws SQLException {
        String sql = "UPDATE notifications SET is_read = TRUE WHERE user_id = ? AND is_read = FALSE";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            return ps.executeUpdate();
        }
    }
}
