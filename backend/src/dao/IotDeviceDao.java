package dao;

import model.IotDevice;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access object for iot_devices. All SQL for IoT devices lives here.
 */
public class IotDeviceDao {
    private static final String BASE_SELECT = """
            SELECT d.id, d.name, d.location, d.default_violation_type_id,
                   vt.code AS default_violation_code, vt.name AS default_violation_name,
                   d.api_key_prefix, d.active, d.last_seen_at, d.created_at
            FROM iot_devices d
            JOIN violation_types vt ON vt.id = d.default_violation_type_id
            """;

    private final ConnectionFactory connectionFactory;

    public IotDeviceDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public List<IotDevice> listAll(boolean activeOnly) throws SQLException {
        String sql = BASE_SELECT + (activeOnly ? " WHERE d.active = TRUE" : "") + " ORDER BY d.created_at DESC, d.id DESC";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            List<IotDevice> list = new ArrayList<>();
            while (rs.next()) {
                list.add(mapRow(rs));
            }
            return list;
        }
    }

    public IotDevice findById(long id) throws SQLException {
        String sql = BASE_SELECT + " WHERE d.id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public IotDevice findByApiKeyHash(String apiKeyHash) throws SQLException {
        String sql = BASE_SELECT + " WHERE d.api_key_hash = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, apiKeyHash);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public IotDevice create(String name, String location, long defaultViolationTypeId,
                            String apiKeyHash, String apiKeyPrefix) throws SQLException {
        String sql = """
                INSERT INTO iot_devices (name, location, default_violation_type_id, api_key_hash, api_key_prefix, active)
                VALUES (?, ?, ?, ?, ?, TRUE)
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, location);
            ps.setLong(3, defaultViolationTypeId);
            ps.setString(4, apiKeyHash);
            ps.setString(5, apiKeyPrefix);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Failed to retrieve created device ID.");
                return findById(keys.getLong(1));
            }
        }
    }

    public IotDevice update(long id, String name, String location, long defaultViolationTypeId) throws SQLException {
        String sql = """
                UPDATE iot_devices
                SET name = ?, location = ?, default_violation_type_id = ?
                WHERE id = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, name);
            ps.setString(2, location);
            ps.setLong(3, defaultViolationTypeId);
            ps.setLong(4, id);
            return ps.executeUpdate() > 0 ? findById(id) : null;
        }
    }

    public IotDevice updateActive(long id, boolean active) throws SQLException {
        String sql = "UPDATE iot_devices SET active = ? WHERE id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, active);
            ps.setLong(2, id);
            return ps.executeUpdate() > 0 ? findById(id) : null;
        }
    }

    public IotDevice rotateKey(long id, String newHash, String newPrefix) throws SQLException {
        String sql = "UPDATE iot_devices SET api_key_hash = ?, api_key_prefix = ? WHERE id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newHash);
            ps.setString(2, newPrefix);
            ps.setLong(3, id);
            return ps.executeUpdate() > 0 ? findById(id) : null;
        }
    }

    public void touchLastSeen(long id) throws SQLException {
        String sql = "UPDATE iot_devices SET last_seen_at = CURRENT_TIMESTAMP WHERE id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.executeUpdate();
        }
    }

    private IotDevice mapRow(ResultSet rs) throws SQLException {
        Timestamp lastSeenTs = rs.getTimestamp("last_seen_at");
        Timestamp createdTs = rs.getTimestamp("created_at");
        return new IotDevice(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getString("location"),
                rs.getLong("default_violation_type_id"),
                rs.getString("default_violation_code"),
                rs.getString("default_violation_name"),
                rs.getString("api_key_prefix"),
                rs.getBoolean("active"),
                lastSeenTs != null ? lastSeenTs.toLocalDateTime() : null,
                createdTs != null ? createdTs.toLocalDateTime() : null
        );
    }
}
