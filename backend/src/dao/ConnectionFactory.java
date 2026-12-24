package dao;

import util.ConfigUtil;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Creates plain JDBC connections to MySQL 8 using config/db.properties.
 */
public class ConnectionFactory {
    private static final String DRIVER_CLASS = "com.mysql.cj.jdbc.Driver";

    static {
        try {
            Class.forName(DRIVER_CLASS);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("MySQL Connector/J driver not found on classpath.", e);
        }
    }

    private final ConfigUtil config;

    public ConnectionFactory(ConfigUtil config) {
        this.config = config;
    }

    public ConfigUtil getConfig() {
        return config;
    }

    /**
     * Connects to the MySQL server without selecting a specific database
     * (used to create traffic_fine_db on first startup).
     */
    public Connection openServerConnection() throws SQLException {
        String url = buildUrl(config.getHost(), config.getPort(), null, config.isSslEnabled());
        return DriverManager.getConnection(url, config.getUsername(), config.getPassword());
    }

    /**
     * Connects to the configured application database.
     */
    public Connection openConnection() throws SQLException {
        String url = buildUrl(config.getHost(), config.getPort(), config.getDbName(), config.isSslEnabled());
        return DriverManager.getConnection(url, config.getUsername(), config.getPassword());
    }

    /**
     * Tests raw MySQL server credentials without writing any configuration file.
     */
    public static String testConnection(String host, int port, String username, String password) {
        String url = buildUrl(host, port, null, false);
        try (Connection conn = DriverManager.getConnection(url, username, password)) {
            if (conn.isValid(5)) {
                return null;
            }
            return "Connected to MySQL, but the connection validation check failed.";
        } catch (SQLException e) {
            return toFriendlyMessage(e, host, port);
        }
    }

    public static String toFriendlyMessage(SQLException e, String host, int port) {
        int code = e.getErrorCode();
        String sqlState = e.getSQLState() == null ? "" : e.getSQLState();
        if (code == 1045 || "28000".equals(sqlState)) {
            return "Access denied: invalid MySQL username or password.";
        }
        if (code == 0 && (sqlState.startsWith("08") || (e.getMessage() != null && e.getMessage().contains("Communications link failure")))) {
            return "Cannot reach MySQL at " + host + ":" + port + ". Make sure the MySQL service is running.";
        }
        if (code == 1044) {
            return "The MySQL user does not have permission to create or access the database.";
        }
        return "MySQL error (" + sqlState + "/" + code + "): unable to connect. Check host, port, and credentials.";
    }

    private static String buildUrl(String host, int port, String dbName, boolean sslEnabled) {
        StringBuilder url = new StringBuilder();
        url.append("jdbc:mysql://").append(host).append(":").append(port);
        if (dbName != null && !dbName.isEmpty()) {
            url.append('/').append(dbName);
        } else {
            url.append('/');
        }
        url.append("?useUnicode=true&characterEncoding=UTF-8")
           .append("&connectionTimeZone=Asia/Kolkata");
        if (sslEnabled) {
            // Verified TLS with certificate & hostname check (TiDB Cloud Serverless)
            url.append("&sslMode=VERIFY_IDENTITY");
        } else {
            url.append("&sslMode=DISABLED&allowPublicKeyRetrieval=true");
        }
        url.append("&connectTimeout=8000")
           .append("&socketTimeout=20000");
        return url.toString();
    }
}
