package dao;

import model.PagedResult;
import model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access object for the users table. All SQL for users lives here.
 */
public class UserDao {
    private final ConnectionFactory connectionFactory;

    public record UserAuthRecord(User user, String passwordHash, String salt) {
    }

    public UserDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public UserAuthRecord findAuthByEmail(String email) throws SQLException {
        String sql = """
                SELECT id, full_name, email, phone, password_hash, salt, role,
                       badge_number, active, must_change_password, created_at
                FROM users
                WHERE email = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new UserAuthRecord(mapUser(rs), rs.getString("password_hash"), rs.getString("salt"));
            }
        }
    }

    public UserAuthRecord findAuthById(long id) throws SQLException {
        String sql = """
                SELECT id, full_name, email, phone, password_hash, salt, role,
                       badge_number, active, must_change_password, created_at
                FROM users
                WHERE id = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new UserAuthRecord(mapUser(rs), rs.getString("password_hash"), rs.getString("salt"));
            }
        }
    }

    public User findById(long id) throws SQLException {
        String sql = """
                SELECT id, full_name, email, phone, role,
                       badge_number, active, must_change_password, created_at
                FROM users
                WHERE id = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapUser(rs) : null;
            }
        }
    }

    public boolean existsByEmail(String email) throws SQLException {
        String sql = "SELECT 1 FROM users WHERE email = ? LIMIT 1";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public User createUser(String fullName, String email, String phone, String passwordHash,
                           String salt, String role, String badgeNumber, boolean mustChangePassword)
            throws SQLException {
        String sql = """
                INSERT INTO users (full_name, email, phone, password_hash, salt, role, badge_number, active, must_change_password)
                VALUES (?, ?, ?, ?, ?, ?, ?, TRUE, ?)
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, fullName);
            ps.setString(2, email);
            ps.setString(3, phone);
            ps.setString(4, passwordHash);
            ps.setString(5, salt);
            ps.setString(6, role);
            if (badgeNumber == null) {
                ps.setNull(7, Types.VARCHAR);
            } else {
                ps.setString(7, badgeNumber);
            }
            ps.setBoolean(8, mustChangePassword);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Failed to retrieve created user ID.");
                }
                return findById(keys.getLong(1));
            }
        }
    }

    public boolean updatePassword(long userId, String passwordHash, String salt, boolean mustChangePassword)
            throws SQLException {
        String sql = """
                UPDATE users
                SET password_hash = ?, salt = ?, must_change_password = ?
                WHERE id = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, passwordHash);
            ps.setString(2, salt);
            ps.setBoolean(3, mustChangePassword);
            ps.setLong(4, userId);
            return ps.executeUpdate() > 0;
        }
    }

    public PagedResult<User> listOfficers(String search, Boolean active, int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE role = 'OFFICER'");
        List<Object> params = new ArrayList<>();

        if (active != null) {
            where.append(" AND active = ?");
            params.add(active);
        }
        if (search != null && !search.isBlank()) {
            String pattern = "%" + search.trim() + "%";
            where.append(" AND (full_name LIKE ? OR email LIKE ? OR phone LIKE ? OR COALESCE(badge_number, '') LIKE ?)");
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }

        String countSql = "SELECT COUNT(*) FROM users" + where;
        String listSql = """
                SELECT id, full_name, email, phone, role,
                       badge_number, active, must_change_password, created_at
                FROM users
                """ + where + " ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?";

        try (Connection conn = connectionFactory.openConnection()) {
            long total;
            try (PreparedStatement ps = conn.prepareStatement(countSql)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getLong(1) : 0L;
                }
            }

            List<User> items = new ArrayList<>();
            int offset = (page - 1) * pageSize;
            try (PreparedStatement ps = conn.prepareStatement(listSql)) {
                int idx = bindParams(ps, params);
                ps.setInt(idx++, pageSize);
                ps.setInt(idx, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        items.add(mapUser(rs));
                    }
                }
            }
            return new PagedResult<>(items, page, pageSize, total);
        }
    }

    public User findOfficerById(long id) throws SQLException {
        String sql = """
                SELECT id, full_name, email, phone, role,
                       badge_number, active, must_change_password, created_at
                FROM users
                WHERE id = ? AND role = 'OFFICER'
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapUser(rs) : null;
            }
        }
    }

    public boolean existsByEmailExcludingId(String email, long excludeId) throws SQLException {
        String sql = "SELECT 1 FROM users WHERE email = ? AND id <> ? LIMIT 1";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            ps.setLong(2, excludeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean existsByBadgeNumber(String badgeNumber, Long excludeId) throws SQLException {
        String sql = excludeId == null
                ? "SELECT 1 FROM users WHERE badge_number = ? LIMIT 1"
                : "SELECT 1 FROM users WHERE badge_number = ? AND id <> ? LIMIT 1";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, badgeNumber);
            if (excludeId != null) {
                ps.setLong(2, excludeId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public User updateOfficer(long id, String fullName, String email, String phone, String badgeNumber)
            throws SQLException {
        String sql = """
                UPDATE users
                SET full_name = ?, email = ?, phone = ?, badge_number = ?
                WHERE id = ? AND role = 'OFFICER'
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, fullName);
            ps.setString(2, email);
            ps.setString(3, phone);
            ps.setString(4, badgeNumber);
            ps.setLong(5, id);
            int updated = ps.executeUpdate();
            return updated > 0 ? findOfficerById(id) : null;
        }
    }

    public User updateOfficerActive(long id, boolean active) throws SQLException {
        String sql = "UPDATE users SET active = ? WHERE id = ? AND role = 'OFFICER'";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, active);
            ps.setLong(2, id);
            int updated = ps.executeUpdate();
            return updated > 0 ? findOfficerById(id) : null;
        }
    }

    private int bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
        int idx = 1;
        for (Object p : params) {
            if (p instanceof Boolean b) {
                ps.setBoolean(idx++, b);
            } else {
                ps.setString(idx++, String.valueOf(p));
            }
        }
        return idx;
    }

    private User mapUser(ResultSet rs) throws SQLException {
        Timestamp createdTs = rs.getTimestamp("created_at");
        LocalDateTime createdAt = createdTs != null ? createdTs.toLocalDateTime() : null;
        return new User(
                rs.getLong("id"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("phone"),
                rs.getString("role"),
                rs.getString("badge_number"),
                rs.getBoolean("active"),
                rs.getBoolean("must_change_password"),
                createdAt
        );
    }
}
