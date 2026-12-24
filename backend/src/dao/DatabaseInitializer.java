package dao;

import util.ConfigUtil;
import util.DatabaseBackupUtil;
import util.PasswordUtil;
import util.Validator;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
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
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Idempotent database bootstrap: creates database, tables, indexes, and seed data
 * only when they do not already exist. Restarting never deletes or duplicates data.
 */
public class DatabaseInitializer {
    private final ConnectionFactory connectionFactory;

    public DatabaseInitializer(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    public void initialize() throws SQLException {
        ConfigUtil config = connectionFactory.getConfig();
        String dbName = config.getDbName();
        if (!dbName.matches("[a-zA-Z0-9_]+")) {
            throw new SQLException("Invalid database name: " + dbName);
        }

        // 1. Open connection to target DB; only run CREATE DATABASE IF NOT EXISTS if unknown database (1049)
        try (Connection conn = openOrCreateDatabase(dbName)) {
            boolean needsMigration = isMigrationNeeded(conn, dbName);
            if (needsMigration && tableExists(conn, dbName, "users")) {
                try {
                    Path backupPath = DatabaseBackupUtil.backupDatabase(conn, dbName);
                    System.out.println("Pre-migration database backup saved to: " + backupPath);
                } catch (IOException e) {
                    if (config.isOnlineMode()) {
                        System.err.println("Warning: could not write pre-migration backup file: " + e.getMessage());
                    } else {
                        throw new SQLException("Pre-migration backup failed; aborting migration: " + e.getMessage(), e);
                    }
                }
            }
            createTables(conn);
            applyAdditiveMigrations(conn, dbName);
            createIndexes(conn, dbName);
            seedData(conn, config);
        }
    }

    private Connection openOrCreateDatabase(String dbName) throws SQLException {
        try {
            return connectionFactory.openConnection();
        } catch (SQLException e) {
            // 1049 = ER_BAD_DB_ERROR (Unknown database)
            if (e.getErrorCode() != 1049) {
                throw e;
            }
        }
        try (Connection serverConn = connectionFactory.openServerConnection();
             Statement stmt = serverConn.createStatement()) {
            stmt.executeUpdate(
                    "CREATE DATABASE IF NOT EXISTS `" + dbName + "` " +
                    "CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
            );
        }
        return connectionFactory.openConnection();
    }

    public Map<String, Object> checkHealth() throws SQLException {
        try (Connection conn = connectionFactory.openConnection()) {
            Map<String, Object> counts = new LinkedHashMap<>();
            counts.put("users", countTable(conn, "users"));
            counts.put("vehicles", countTable(conn, "vehicles"));
            counts.put("violationTypes", countTable(conn, "violation_types"));
            counts.put("fines", countTable(conn, "fines"));
            counts.put("payments", countTable(conn, "payments"));
            return counts;
        }
    }

    private long countTable(Connection conn, String tableName) throws SQLException {
        String sql = switch (tableName) {
            case "users" -> "SELECT COUNT(*) FROM users";
            case "vehicles" -> "SELECT COUNT(*) FROM vehicles";
            case "violation_types" -> "SELECT COUNT(*) FROM violation_types";
            case "fines" -> "SELECT COUNT(*) FROM fines";
            case "payments" -> "SELECT COUNT(*) FROM payments";
            default -> throw new IllegalArgumentException("Unsupported table: " + tableName);
        };
        try (PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    private void createTables(Connection conn) throws SQLException {
        String[] ddl = {
                """
                CREATE TABLE IF NOT EXISTS users (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    full_name VARCHAR(120) NOT NULL,
                    email VARCHAR(160) NOT NULL,
                    phone VARCHAR(20) NOT NULL,
                    password_hash VARCHAR(255) NOT NULL,
                    salt VARCHAR(255) NOT NULL,
                    role ENUM('ADMIN', 'OFFICER', 'OWNER') NOT NULL,
                    badge_number VARCHAR(50) NULL,
                    active BOOLEAN NOT NULL DEFAULT TRUE,
                    must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE KEY uk_users_email (email)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """,
                """
                CREATE TABLE IF NOT EXISTS vehicles (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    vehicle_number VARCHAR(20) NOT NULL,
                    owner_name VARCHAR(120) NOT NULL,
                    owner_phone VARCHAR(20) NOT NULL,
                    owner_user_id BIGINT NULL,
                    vehicle_type VARCHAR(50) NOT NULL,
                    model VARCHAR(100) NOT NULL,
                    UNIQUE KEY uk_vehicles_number (vehicle_number),
                    CONSTRAINT fk_vehicles_owner_user FOREIGN KEY (owner_user_id)
                        REFERENCES users(id) ON DELETE SET NULL ON UPDATE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """,
                """
                CREATE TABLE IF NOT EXISTS violation_types (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    code VARCHAR(40) NOT NULL,
                    name VARCHAR(120) NOT NULL,
                    description TEXT NULL,
                    fine_amount DECIMAL(10, 2) NOT NULL,
                    active BOOLEAN NOT NULL DEFAULT TRUE,
                    UNIQUE KEY uk_violation_types_code (code)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """,
                """
                CREATE TABLE IF NOT EXISTS fines (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    challan_number VARCHAR(40) NOT NULL,
                    vehicle_id BIGINT NOT NULL,
                    violation_type_id BIGINT NOT NULL,
                    officer_id BIGINT NOT NULL,
                    amount DECIMAL(10, 2) NOT NULL,
                    location VARCHAR(200) NOT NULL,
                    violation_time DATETIME NOT NULL,
                    due_date DATE NOT NULL,
                    status ENUM('PENDING', 'PAID', 'CANCELLED') NOT NULL DEFAULT 'PENDING',
                    cancel_reason VARCHAR(255) NULL,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE KEY uk_fines_challan_number (challan_number),
                    CONSTRAINT fk_fines_vehicle FOREIGN KEY (vehicle_id)
                        REFERENCES vehicles(id) ON DELETE RESTRICT ON UPDATE CASCADE,
                    CONSTRAINT fk_fines_violation_type FOREIGN KEY (violation_type_id)
                        REFERENCES violation_types(id) ON DELETE RESTRICT ON UPDATE CASCADE,
                    CONSTRAINT fk_fines_officer FOREIGN KEY (officer_id)
                        REFERENCES users(id) ON DELETE RESTRICT ON UPDATE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """,
                """
                CREATE TABLE IF NOT EXISTS payments (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    fine_id BIGINT NOT NULL,
                    receipt_number VARCHAR(40) NOT NULL,
                    amount DECIMAL(10, 2) NOT NULL,
                    method ENUM('UPI', 'CARD', 'NETBANKING') NOT NULL,
                    paid_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE KEY uk_payments_fine_id (fine_id),
                    UNIQUE KEY uk_payments_receipt_number (receipt_number),
                    CONSTRAINT fk_payments_fine FOREIGN KEY (fine_id)
                        REFERENCES fines(id) ON DELETE RESTRICT ON UPDATE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """,
                """
                CREATE TABLE IF NOT EXISTS iot_devices (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    name VARCHAR(120) NOT NULL,
                    location VARCHAR(200) NOT NULL,
                    default_violation_type_id BIGINT NOT NULL,
                    api_key_hash VARCHAR(64) NOT NULL,
                    api_key_prefix VARCHAR(32) NOT NULL,
                    active BOOLEAN NOT NULL DEFAULT TRUE,
                    last_seen_at DATETIME NULL,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE KEY uk_iot_devices_api_key_hash (api_key_hash),
                    CONSTRAINT fk_iot_devices_vt FOREIGN KEY (default_violation_type_id)
                        REFERENCES violation_types(id) ON DELETE RESTRICT ON UPDATE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """,
                """
                CREATE TABLE IF NOT EXISTS iot_captures (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    device_id BIGINT NOT NULL,
                    violation_code VARCHAR(40) NOT NULL,
                    violation_type_id BIGINT NULL,
                    image_path VARCHAR(255) NOT NULL,
                    image_mime VARCHAR(50) NOT NULL,
                    image_sha256 VARCHAR(64) NOT NULL,
                    image_size_bytes BIGINT NOT NULL,
                    captured_at DATETIME NOT NULL,
                    ocr_raw_text TEXT NULL,
                    ocr_plate VARCHAR(20) NULL,
                    ocr_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                    reviewed_plate VARCHAR(20) NULL,
                    status ENUM('PENDING', 'APPROVED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
                    reviewed_by BIGINT NULL,
                    reviewed_at DATETIME NULL,
                    review_note VARCHAR(255) NULL,
                    fine_id BIGINT NULL,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT fk_iot_captures_device FOREIGN KEY (device_id)
                        REFERENCES iot_devices(id) ON DELETE RESTRICT ON UPDATE CASCADE,
                    CONSTRAINT fk_iot_captures_vt FOREIGN KEY (violation_type_id)
                        REFERENCES violation_types(id) ON DELETE SET NULL ON UPDATE CASCADE,
                    CONSTRAINT fk_iot_captures_reviewer FOREIGN KEY (reviewed_by)
                        REFERENCES users(id) ON DELETE SET NULL ON UPDATE CASCADE,
                    CONSTRAINT fk_iot_captures_fine FOREIGN KEY (fine_id)
                        REFERENCES fines(id) ON DELETE SET NULL ON UPDATE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """,
                """
                CREATE TABLE IF NOT EXISTS notifications (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    title VARCHAR(120) NOT NULL,
                    message VARCHAR(400) NOT NULL,
                    type VARCHAR(30) NOT NULL DEFAULT 'INFO',
                    related_fine_id BIGINT NULL,
                    is_read BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id)
                        REFERENCES users(id) ON DELETE CASCADE ON UPDATE CASCADE,
                    CONSTRAINT fk_notifications_fine FOREIGN KEY (related_fine_id)
                        REFERENCES fines(id) ON DELETE SET NULL ON UPDATE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """
        };

        try (Statement stmt = conn.createStatement()) {
            for (String sql : ddl) {
                stmt.executeUpdate(sql);
            }
        }
    }

    private void createIndexes(Connection conn, String dbName) throws SQLException {
        ensureIndex(conn, dbName, "vehicles", "idx_vehicles_vehicle_number", "vehicle_number");
        ensureIndex(conn, dbName, "vehicles", "idx_vehicles_owner_phone", "owner_phone");
        ensureIndex(conn, dbName, "vehicles", "idx_vehicles_owner_user_id", "owner_user_id");
        ensureIndex(conn, dbName, "fines", "idx_fines_status", "status");
        ensureIndex(conn, dbName, "fines", "idx_fines_vehicle_id", "vehicle_id");
        ensureIndex(conn, dbName, "fines", "idx_fines_violation_type_id", "violation_type_id");
        ensureIndex(conn, dbName, "fines", "idx_fines_officer_id", "officer_id");
        ensureIndex(conn, dbName, "fines", "idx_fines_violation_time", "violation_time");
        ensureIndex(conn, dbName, "fines", "idx_fines_due_date", "due_date");
        ensureIndex(conn, dbName, "fines", "idx_fines_capture_id", "capture_id");
        ensureIndex(conn, dbName, "payments", "idx_payments_paid_at", "paid_at");
        ensureIndex(conn, dbName, "iot_captures", "idx_iot_captures_status", "status");
        ensureIndex(conn, dbName, "iot_captures", "idx_iot_captures_device_sha", "device_id, image_sha256");
        ensureIndex(conn, dbName, "iot_captures", "idx_iot_captures_captured_at", "captured_at");
        ensureIndex(conn, dbName, "notifications", "idx_notifications_user_read", "user_id, is_read");
    }

    private boolean isMigrationNeeded(Connection conn, String dbName) throws SQLException {
        return !tableExists(conn, dbName, "iot_devices")
                || !tableExists(conn, dbName, "iot_captures")
                || !tableExists(conn, dbName, "notifications")
                || !columnExists(conn, dbName, "fines", "capture_id");
    }

    private boolean tableExists(Connection conn, String dbName, String table) throws SQLException {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dbName);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private boolean columnExists(Connection conn, String dbName, String table, String column) throws SQLException {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? AND COLUMN_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dbName);
            ps.setString(2, table);
            ps.setString(3, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private boolean foreignKeyExists(Connection conn, String dbName, String table, String constraintName) throws SQLException {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? AND CONSTRAINT_NAME = ? AND CONSTRAINT_TYPE = 'FOREIGN KEY'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dbName);
            ps.setString(2, table);
            ps.setString(3, constraintName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private void applyAdditiveMigrations(Connection conn, String dbName) throws SQLException {
        if (!columnExists(conn, dbName, "fines", "capture_id")) {
            try (Statement stmt = conn.createStatement()) {
                stmt.executeUpdate("ALTER TABLE fines ADD COLUMN capture_id BIGINT NULL");
            }
        }
        if (!foreignKeyExists(conn, dbName, "fines", "fk_fines_capture")) {
            try (Statement stmt = conn.createStatement()) {
                stmt.executeUpdate(
                        "ALTER TABLE fines ADD CONSTRAINT fk_fines_capture " +
                        "FOREIGN KEY (capture_id) REFERENCES iot_captures(id) ON DELETE SET NULL ON UPDATE CASCADE"
                );
            }
        }
    }

    private void ensureIndex(Connection conn, String dbName, String table, String indexName, String columns) throws SQLException {
        String checkSql = """
                SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
                WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? AND INDEX_NAME = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
            ps.setString(1, dbName);
            ps.setString(2, table);
            ps.setString(3, indexName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) > 0) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("CREATE INDEX `" + indexName + "` ON `" + table + "` (" + columns + ")");
        }
    }

    private void seedData(Connection conn, ConfigUtil config) throws SQLException {
        boolean prevAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            // Standard violation types catalog (non-sensitive reference data, idempotent by code)
            long vtSpeed = ensureViolationType(conn, "OVER_SPEED", "Over Speeding",
                    "Exceeding the posted speed limit on city roads or highways.", new BigDecimal("1000.00"));
            long vtHelmet = ensureViolationType(conn, "NO_HELMET", "Riding Without Helmet",
                    "Two-wheeler rider or pillion not wearing a safety helmet.", new BigDecimal("500.00"));
            long vtSignal = ensureViolationType(conn, "RED_LIGHT", "Jumping Red Light",
                    "Failing to stop at a red traffic signal.", new BigDecimal("1000.00"));
            long vtSeatbelt = ensureViolationType(conn, "NO_SEATBELT", "Driving Without Seatbelt",
                    "Driver or front passenger not wearing a seatbelt.", new BigDecimal("500.00"));
            long vtPark = ensureViolationType(conn, "WRONG_PARK", "Illegal Parking",
                    "Parking in a no-parking zone or obstructing traffic flow.", new BigDecimal("300.00"));
            long vtPhone = ensureViolationType(conn, "PHONE_DRIVE", "Mobile Phone While Driving",
                    "Using a handheld mobile device while operating a vehicle.", new BigDecimal("1500.00"));
            long vtLicense = ensureViolationType(conn, "NO_LICENSE", "Driving Without License",
                    "Operating a motor vehicle without a valid driving license.", new BigDecimal("2000.00"));
            long vtDrunk = ensureViolationType(conn, "DRUNK_DRIVE", "Drunk Driving",
                    "Operating a vehicle under the influence of alcohol.", new BigDecimal("5000.00"));

            if (vtLicense <= 0 || vtDrunk <= 0) {
                throw new SQLException("Failed to seed violation types.");
            }

            if (config.isOnlineMode()) {
                // Online mode: NEVER seed demo passwords or demo accounts.
                // Ensure an Admin account exists using ADMIN_EMAIL & ADMIN_PASSWORD env vars.
                seedOnlineAdmin(conn, config);
                conn.commit();
                return;
            }

            // Local mode (run.bat): seed demo accounts & sample records idempotently
            long adminId = ensureUser(conn,
                    "System Administrator", "admin@trafficfine.local", "9000000001",
                    "Admin@123", "ADMIN", null, true);
            long officerId = ensureUser(conn,
                    "Arjun Kumar", "officer@trafficfine.local", "9000000002",
                    "Officer@123", "OFFICER", "TN-TRF-1001", true);
            long ownerId = ensureUser(conn,
                    "Priya Nair", "owner@trafficfine.local", "9876543210",
                    "Owner@123", "OWNER", null, false);

            if (adminId <= 0) {
                throw new SQLException("Failed to seed admin user.");
            }

            long v1Id = ensureVehicle(conn, "TN49AB1234", "Priya Nair", "9876543210",
                    ownerId, "Two-Wheeler", "Honda Activa 6G");
            long v2Id = ensureVehicle(conn, "TN49CD5678", "Priya Nair", "9876543210",
                    null, "Car", "Hyundai i20");
            long v3Id = ensureVehicle(conn, "KA01EF9012", "Karthik Rao", "9123456780",
                    null, "Car", "Maruti Swift");

            if (countTable(conn, "fines") == 0) {
                LocalDate today = LocalDate.now();
                int year = today.getYear();

                ensureFine(conn, String.format("CHL-%d-00001", year),
                        v1Id, vtHelmet, officerId, new BigDecimal("500.00"),
                        "Anna Salai Junction, Chennai",
                        today.minusDays(5).atTime(10, 15),
                        today.plusDays(25), "PENDING", null,
                        today.minusDays(5).atTime(10, 20));

                ensureFine(conn, String.format("CHL-%d-00002", year),
                        v1Id, vtSignal, officerId, new BigDecimal("1000.00"),
                        "T. Nagar Signal, Chennai",
                        today.minusDays(42).atTime(18, 40),
                        today.minusDays(12), "PENDING", null,
                        today.minusDays(42).atTime(18, 45));

                long paidFineId = ensureFine(conn, String.format("CHL-%d-00003", year),
                        v1Id, vtPark, officerId, new BigDecimal("300.00"),
                        "Velachery Main Road, Chennai",
                        today.minusDays(20).atTime(14, 10),
                        today.plusDays(10), "PAID", null,
                        today.minusDays(20).atTime(14, 12));
                ensurePayment(conn, paidFineId, String.format("RCP-%d-00001", year),
                        new BigDecimal("300.00"), "UPI",
                        today.minusDays(18).atTime(19, 30));

                ensureFine(conn, String.format("CHL-%d-00004", year),
                        v2Id, vtSeatbelt, officerId, new BigDecimal("500.00"),
                        "OMR Toll Plaza, Chennai",
                        today.minusDays(15).atTime(9, 5),
                        today.plusDays(15), "CANCELLED", "Duplicate camera capture verified by supervisor.",
                        today.minusDays(15).atTime(9, 10));

                ensureFine(conn, String.format("CHL-%d-00005", year),
                        v3Id, vtSpeed, officerId, new BigDecimal("1000.00"),
                        "Outer Ring Road, Bengaluru",
                        today.minusDays(8).atTime(16, 20),
                        today.plusDays(22), "PENDING", null,
                        today.minusDays(8).atTime(16, 25));

                ensureFine(conn, String.format("CHL-%d-00006", year),
                        v3Id, vtPhone, officerId, new BigDecimal("1500.00"),
                        "MG Road, Bengaluru",
                        today.minusDays(3).atTime(11, 50),
                        today.plusDays(27), "PENDING", null,
                        today.minusDays(3).atTime(11, 55));
            }

            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(prevAutoCommit);
        }
    }

    private void seedOnlineAdmin(Connection conn, ConfigUtil config) throws SQLException {
        String countAdminSql = "SELECT COUNT(*) FROM users WHERE role = 'ADMIN'";
        long adminCount;
        try (PreparedStatement ps = conn.prepareStatement(countAdminSql);
             ResultSet rs = ps.executeQuery()) {
            adminCount = rs.next() ? rs.getLong(1) : 0L;
        }
        if (adminCount > 0) {
            return; // Existing admin already configured
        }
        String rawEmail = config.getAdminEmail();
        String rawPass = config.getAdminPassword();
        if (rawEmail == null || rawEmail.isBlank() || rawPass == null || rawPass.isBlank()) {
            throw new IllegalStateException(
                    "No ADMIN user exists in database. Set ADMIN_EMAIL and ADMIN_PASSWORD environment variables to create one."
            );
        }
        String email = Validator.validateEmail(rawEmail);
        Validator.validatePasswordStrength(rawPass, "ADMIN_PASSWORD");
        ensureUser(conn, "System Administrator", email, "9000000000", rawPass, "ADMIN", null, false);
        System.out.println("Initial online ADMIN account created for: " + email);
    }

    private long ensureUser(Connection conn, String fullName, String email, String phone,
                            String rawPassword, String role, String badgeNumber, boolean mustChangePassword)
            throws SQLException {
        Long existing = findIdByString(conn, "SELECT id FROM users WHERE email = ?", email);
        if (existing != null) {
            return existing;
        }
        PasswordUtil.PasswordHash hash = PasswordUtil.hashPassword(rawPassword);
        String sql = """
                INSERT INTO users (full_name, email, phone, password_hash, salt, role, badge_number, active, must_change_password)
                VALUES (?, ?, ?, ?, ?, ?, ?, TRUE, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, fullName);
            ps.setString(2, email);
            ps.setString(3, phone);
            ps.setString(4, hash.hash());
            ps.setString(5, hash.salt());
            ps.setString(6, role);
            if (badgeNumber == null) {
                ps.setNull(7, Types.VARCHAR);
            } else {
                ps.setString(7, badgeNumber);
            }
            ps.setBoolean(8, mustChangePassword);
            ps.executeUpdate();
            return readGeneratedId(ps);
        }
    }

    private long ensureVehicle(Connection conn, String vehicleNumber, String ownerName, String ownerPhone,
                               Long ownerUserId, String vehicleType, String model) throws SQLException {
        Long existing = findIdByString(conn, "SELECT id FROM vehicles WHERE vehicle_number = ?", vehicleNumber);
        if (existing != null) {
            return existing;
        }
        String sql = """
                INSERT INTO vehicles (vehicle_number, owner_name, owner_phone, owner_user_id, vehicle_type, model)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, vehicleNumber);
            ps.setString(2, ownerName);
            ps.setString(3, ownerPhone);
            if (ownerUserId == null) {
                ps.setNull(4, Types.BIGINT);
            } else {
                ps.setLong(4, ownerUserId);
            }
            ps.setString(5, vehicleType);
            ps.setString(6, model);
            ps.executeUpdate();
            return readGeneratedId(ps);
        }
    }

    private long ensureViolationType(Connection conn, String code, String name,
                                     String description, BigDecimal fineAmount) throws SQLException {
        Long existing = findIdByString(conn, "SELECT id FROM violation_types WHERE code = ?", code);
        if (existing != null) {
            return existing;
        }
        String sql = """
                INSERT INTO violation_types (code, name, description, fine_amount, active)
                VALUES (?, ?, ?, ?, TRUE)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, code);
            ps.setString(2, name);
            ps.setString(3, description);
            ps.setBigDecimal(4, fineAmount);
            ps.executeUpdate();
            return readGeneratedId(ps);
        }
    }

    private long ensureFine(Connection conn, String challanNumber, long vehicleId, long violationTypeId,
                            long officerId, BigDecimal amount, String location, LocalDateTime violationTime,
                            LocalDate dueDate, String status, String cancelReason, LocalDateTime createdAt)
            throws SQLException {
        Long existing = findIdByString(conn, "SELECT id FROM fines WHERE challan_number = ?", challanNumber);
        if (existing != null) {
            return existing;
        }
        String sql = """
                INSERT INTO fines (challan_number, vehicle_id, violation_type_id, officer_id, amount,
                                   location, violation_time, due_date, status, cancel_reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, challanNumber);
            ps.setLong(2, vehicleId);
            ps.setLong(3, violationTypeId);
            ps.setLong(4, officerId);
            ps.setBigDecimal(5, amount);
            ps.setString(6, location);
            ps.setTimestamp(7, Timestamp.valueOf(violationTime));
            ps.setDate(8, Date.valueOf(dueDate));
            ps.setString(9, status);
            if (cancelReason == null) {
                ps.setNull(10, Types.VARCHAR);
            } else {
                ps.setString(10, cancelReason);
            }
            ps.setTimestamp(11, Timestamp.valueOf(createdAt));
            ps.executeUpdate();
            return readGeneratedId(ps);
        }
    }

    private void ensurePayment(Connection conn, long fineId, String receiptNumber,
                               BigDecimal amount, String method, LocalDateTime paidAt) throws SQLException {
        Long existing = findIdByString(conn, "SELECT id FROM payments WHERE receipt_number = ?", receiptNumber);
        if (existing != null) {
            return;
        }
        String sql = """
                INSERT INTO payments (fine_id, receipt_number, amount, method, paid_at)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, fineId);
            ps.setString(2, receiptNumber);
            ps.setBigDecimal(3, amount);
            ps.setString(4, method);
            ps.setTimestamp(5, Timestamp.valueOf(paidAt));
            ps.executeUpdate();
        }
    }

    private Long findIdByString(Connection conn, String sql, String value) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    private long readGeneratedId(PreparedStatement ps) throws SQLException {
        try (ResultSet keys = ps.getGeneratedKeys()) {
            if (keys.next()) {
                return keys.getLong(1);
            }
            throw new SQLException("Expected generated key, none returned.");
        }
    }
}
