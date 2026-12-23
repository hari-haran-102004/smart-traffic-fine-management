package dao;

import model.PagedResult;
import model.Vehicle;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access object for vehicles. All SQL for vehicles lives here.
 */
public class VehicleDao {
    private final ConnectionFactory connectionFactory;

    public VehicleDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public PagedResult<Vehicle> listAll(String search, int page, int pageSize) throws SQLException {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<String> params = new ArrayList<>();
        if (search != null && !search.isBlank()) {
            String pattern = "%" + search.trim() + "%";
            where.append(" AND (vehicle_number LIKE ? OR owner_name LIKE ? OR owner_phone LIKE ? OR model LIKE ?)");
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }

        String countSql = "SELECT COUNT(*) FROM vehicles" + where;
        String listSql = """
                SELECT id, vehicle_number, owner_name, owner_phone, owner_user_id, vehicle_type, model
                FROM vehicles
                """ + where + " ORDER BY vehicle_number ASC LIMIT ? OFFSET ?";

        try (Connection conn = connectionFactory.openConnection()) {
            long total;
            try (PreparedStatement ps = conn.prepareStatement(countSql)) {
                for (int i = 0; i < params.size(); i++) ps.setString(i + 1, params.get(i));
                try (ResultSet rs = ps.executeQuery()) {
                    total = rs.next() ? rs.getLong(1) : 0L;
                }
            }

            List<Vehicle> items = new ArrayList<>();
            int offset = (page - 1) * pageSize;
            try (PreparedStatement ps = conn.prepareStatement(listSql)) {
                int idx = 1;
                for (String p : params) ps.setString(idx++, p);
                ps.setInt(idx++, pageSize);
                ps.setInt(idx, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) items.add(mapRow(rs));
                }
            }
            return new PagedResult<>(items, page, pageSize, total);
        }
    }

    public List<Vehicle> listByOwnerUserId(long ownerUserId) throws SQLException {
        String sql = """
                SELECT id, vehicle_number, owner_name, owner_phone, owner_user_id, vehicle_type, model
                FROM vehicles
                WHERE owner_user_id = ?
                ORDER BY vehicle_number ASC
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, ownerUserId);
            List<Vehicle> list = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapRow(rs));
            }
            return list;
        }
    }

    public Vehicle findById(long id) throws SQLException {
        String sql = """
                SELECT id, vehicle_number, owner_name, owner_phone, owner_user_id, vehicle_type, model
                FROM vehicles
                WHERE id = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public Vehicle findByVehicleNumber(String vehicleNumber) throws SQLException {
        String sql = """
                SELECT id, vehicle_number, owner_name, owner_phone, owner_user_id, vehicle_type, model
                FROM vehicles
                WHERE vehicle_number = ?
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, vehicleNumber);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    public Vehicle create(String vehicleNumber, String ownerName, String ownerPhone,
                          String vehicleType, String model) throws SQLException {
        String sql = """
                INSERT INTO vehicles (vehicle_number, owner_name, owner_phone, owner_user_id, vehicle_type, model)
                VALUES (?, ?, ?, NULL, ?, ?)
                """;
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, vehicleNumber);
            ps.setString(2, ownerName);
            ps.setString(3, ownerPhone);
            ps.setString(4, vehicleType);
            ps.setString(5, model);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Failed to retrieve created vehicle ID.");
                return findById(keys.getLong(1));
            }
        }
    }

    public boolean linkToOwner(long vehicleId, long ownerUserId) throws SQLException {
        String sql = "UPDATE vehicles SET owner_user_id = ? WHERE id = ? AND owner_user_id IS NULL";
        try (Connection conn = connectionFactory.openConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, ownerUserId);
            ps.setLong(2, vehicleId);
            return ps.executeUpdate() > 0;
        }
    }

    private Vehicle mapRow(ResultSet rs) throws SQLException {
        long ownerId = rs.getLong("owner_user_id");
        Long ownerUserId = rs.wasNull() ? null : ownerId;
        return new Vehicle(
                rs.getLong("id"),
                rs.getString("vehicle_number"),
                rs.getString("owner_name"),
                rs.getString("owner_phone"),
                ownerUserId,
                rs.getString("vehicle_type"),
                rs.getString("model")
        );
    }
}
