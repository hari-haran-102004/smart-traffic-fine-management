package dao;

import model.PagedResult;
import model.ViolationType;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access object for violation_types. All SQL for violation types lives here.
 */
public class ViolationTypeDao {
    private final ConnectionFactory connectionFactory;

    public ViolationTypeDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public PagedResult<ViolationType> list(String search, Boolean active, int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();

        if (active != null) {
            where.append(" AND active = ?");
            params.add(active);
        }
        if (search != null && !search.isBlank()) {
            String pattern = "%" + search.trim() + "%";
            where.append(" AND (code LIKE ? OR name LIKE ? OR COALESCE(description, '') LIKE ?)");
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }

        String countSql = "SELECT COUNT(*) FROM violation_types" + where;
        String listSql = """
                SELECT id, code, name, description, fine_amount, active
                FROM violation_types
                """ + where + " ORDER BY active DESC, name ASC, id ASC LIMIT ? OFFSET ?";

        try (Connection conn = connectionFactory.openConnection()) {
            long total;
            try (PreparedStatement ps = conn.prepareStatement(countSql)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getLong(1) : 0L;
                }
            }

            List<ViolationType> items = new ArrayList<>();
            int offset = (page - 1) * pageSize;
            try (PreparedStatement ps = conn.prepareStatement(listSql)) {
                int idx = bindParams(ps, params);
                ps.setInt(idx++, pageSize);
                ps.setInt(idx, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        items.add(mapRow(rs));
                    }
                }
            }
            return new PagedResult<>(items, page, pageSize, total);
        }
    }

    public ViolationType findById(long id) throws SQLException {
        String sql = "SELECT id, code, name, description, fine_amount, active FROM violation_types WHERE id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public boolean existsByCode(String code, Long excludeId) throws SQLException {
        String sql = excludeId == null
                ? "SELECT 1 FROM violation_types WHERE code = ? LIMIT 1"
                : "SELECT 1 FROM violation_types WHERE code = ? AND id <> ? LIMIT 1";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, code);
            if (excludeId != null) {
                ps.setLong(2, excludeId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public ViolationType create(String code, String name, String description, BigDecimal fineAmount)
            throws SQLException {
        String sql = """
                INSERT INTO violation_types (code, name, description, fine_amount, active)
                VALUES (?, ?, ?, ?, TRUE)
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, code);
            ps.setString(2, name);
            if (description == null || description.isBlank()) {
                ps.setNull(3, Types.VARCHAR);
            } else {
                ps.setString(3, description);
            }
            ps.setBigDecimal(4, fineAmount);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Failed to retrieve created violation type ID.");
                }
                return findById(keys.getLong(1));
            }
        }
    }

    public ViolationType update(long id, String code, String name, String description, BigDecimal fineAmount)
            throws SQLException {
        String sql = """
                UPDATE violation_types
                SET code = ?, name = ?, description = ?, fine_amount = ?
                WHERE id = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, code);
            ps.setString(2, name);
            if (description == null || description.isBlank()) {
                ps.setNull(3, Types.VARCHAR);
            } else {
                ps.setString(3, description);
            }
            ps.setBigDecimal(4, fineAmount);
            ps.setLong(5, id);
            return ps.executeUpdate() > 0 ? findById(id) : null;
        }
    }

    public ViolationType updateActive(long id, boolean active) throws SQLException {
        String sql = "UPDATE violation_types SET active = ? WHERE id = ?";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, active);
            ps.setLong(2, id);
            return ps.executeUpdate() > 0 ? findById(id) : null;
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

    private ViolationType mapRow(ResultSet rs) throws SQLException {
        return new ViolationType(
                rs.getLong("id"),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getBigDecimal("fine_amount"),
                rs.getBoolean("active")
        );
    }
}
