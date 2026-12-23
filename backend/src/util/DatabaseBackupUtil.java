package util;

import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure-JDBC SQL backup helper (works even when mysqldump is not on PATH).
 * Writes a timestamped snapshot into backups/ before schema migrations run.
 */
public final class DatabaseBackupUtil {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private DatabaseBackupUtil() {
    }

    public static Path backupDatabase(Connection conn, String dbName) throws SQLException, IOException {
        Path backupDir = Paths.get("backups").toAbsolutePath().normalize();
        Files.createDirectories(backupDir);
        Path outFile = backupDir.resolve(dbName + "_backup_" + LocalDateTime.now().format(TS) + ".sql");

        List<String> tables = listTables(conn, dbName);
        try (BufferedWriter w = Files.newBufferedWriter(outFile, StandardCharsets.UTF_8)) {
            w.write("-- TrafficFine automated pre-migration backup\n");
            w.write("-- Database: " + dbName + "\n");
            w.write("-- Created: " + LocalDateTime.now() + "\n");
            w.write("SET FOREIGN_KEY_CHECKS=0;\n\n");

            for (String table : tables) {
                w.write("-- Table: " + table + "\n");
                String createSql = showCreateTable(conn, table);
                if (createSql != null) {
                    w.write(createSql + ";\n");
                }
                dumpRows(conn, table, w);
                w.write("\n");
            }
            w.write("SET FOREIGN_KEY_CHECKS=1;\n");
        }
        return outFile;
    }

    private static List<String> listTables(Connection conn, String dbName) throws SQLException {
        String sql = "SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = 'BASE TABLE' ORDER BY TABLE_NAME";
        List<String> tables = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, dbName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString(1);
                    if (name.matches("[a-zA-Z0-9_]+")) {
                        tables.add(name);
                    }
                }
            }
        }
        return tables;
    }

    private static String showCreateTable(Connection conn, String table) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SHOW CREATE TABLE `" + table + "`")) {
            return rs.next() ? rs.getString(2) : null;
        }
    }

    private static void dumpRows(Connection conn, String table, BufferedWriter w) throws SQLException, IOException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM `" + table + "`")) {
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            while (rs.next()) {
                StringBuilder sb = new StringBuilder();
                sb.append("INSERT INTO `").append(table).append("` (");
                for (int i = 1; i <= cols; i++) {
                    if (i > 1) sb.append(", ");
                    sb.append('`').append(meta.getColumnName(i)).append('`');
                }
                sb.append(") VALUES (");
                for (int i = 1; i <= cols; i++) {
                    if (i > 1) sb.append(", ");
                    Object val = rs.getObject(i);
                    sb.append(formatSqlValue(val));
                }
                sb.append(");\n");
                w.write(sb.toString());
            }
        }
    }

    private static String formatSqlValue(Object val) {
        if (val == null) return "NULL";
        if (val instanceof Boolean b) return b ? "1" : "0";
        if (val instanceof Number n) {
            if (n instanceof BigDecimal bd) return bd.toPlainString();
            return n.toString();
        }
        String s = String.valueOf(val)
                .replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
        return "'" + s + "'";
    }
}
