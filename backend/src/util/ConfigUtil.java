package util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Loads and persists database and server configuration in config/db.properties.
 */
public final class ConfigUtil {
    public static final String DEFAULT_CONFIG_PATH = "config/db.properties";
    public static final String DEFAULT_DB_NAME = "traffic_fine_db";
    public static final int DEFAULT_DB_PORT = 3306;
    public static final int DEFAULT_SERVER_PORT = 8080;
    public static final String DEFAULT_TESSERACT_PATH = "C:\\Users\\Admin\\Downloads\\tesseract.exe";
    public static final String DEFAULT_TESSDATA_PATH = "C:\\Users\\Admin\\Downloads\\tessdata";

    private final String host;
    private final int port;
    private final String dbName;
    private final String username;
    private final String password;
    private final int serverPort;
    private final boolean sslEnabled;
    private final boolean onlineMode;
    private final String adminEmail;
    private final String adminPassword;
    private final String tesseractPath;
    private final String tessdataPath;

    public ConfigUtil(String host, int port, String dbName, String username, String password, int serverPort) {
        this(host, port, dbName, username, password, serverPort, false, false, null, null,
                DEFAULT_TESSERACT_PATH, DEFAULT_TESSDATA_PATH);
    }

    public ConfigUtil(String host, int port, String dbName, String username, String password, int serverPort,
                      String tesseractPath, String tessdataPath) {
        this(host, port, dbName, username, password, serverPort, false, false, null, null,
                tesseractPath, tessdataPath);
    }

    public ConfigUtil(String host, int port, String dbName, String username, String password, int serverPort,
                      boolean sslEnabled, boolean onlineMode, String adminEmail, String adminPassword,
                      String tesseractPath, String tessdataPath) {
        this.host = host;
        this.port = port;
        this.dbName = dbName;
        this.username = username;
        this.password = password;
        this.serverPort = serverPort;
        this.sslEnabled = sslEnabled;
        this.onlineMode = onlineMode;
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.tesseractPath = tesseractPath;
        this.tessdataPath = tessdataPath;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getDbName() {
        return dbName;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public int getServerPort() {
        return serverPort;
    }

    public boolean isSslEnabled() {
        return sslEnabled;
    }

    public boolean isOnlineMode() {
        return onlineMode;
    }

    public String getAdminEmail() {
        return adminEmail;
    }

    public String getAdminPassword() {
        return adminPassword;
    }

    public String getTesseractPath() {
        return tesseractPath;
    }

    public String getTessdataPath() {
        return tessdataPath;
    }

    public static Path resolveConfigPath() {
        return Paths.get(DEFAULT_CONFIG_PATH).toAbsolutePath().normalize();
    }

    public static boolean exists() {
        return Files.isRegularFile(resolveConfigPath());
    }

    public static ConfigUtil load() {
        Path path = resolveConfigPath();
        Properties props = new Properties();
        boolean hasFile = Files.isRegularFile(path);
        if (hasFile) {
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("Unable to read config/db.properties: " + e.getMessage(), e);
            }
        } else if (System.getenv("DB_HOST") == null && System.getenv("DB_USER") == null) {
            throw new IllegalStateException("Configuration file not found: " + path + " (and DB_HOST/DB_USER env vars are not set).");
        }

        String host = firstNonBlank(System.getenv("DB_HOST"), props.getProperty("db.host"), "localhost");
        boolean sslEnabled = Boolean.parseBoolean(firstNonBlank(System.getenv("DB_SSL"), props.getProperty("db.ssl"), "false"));
        int defaultDbPort = sslEnabled ? 4000 : DEFAULT_DB_PORT;
        int port = parsePort(firstNonBlank(System.getenv("DB_PORT"), props.getProperty("db.port")), defaultDbPort, "db.port");
        String dbName = firstNonBlank(System.getenv("DB_NAME"), props.getProperty("db.name"), DEFAULT_DB_NAME);
        String username = firstNonBlank(System.getenv("DB_USER"), props.getProperty("db.username"));
        String envPass = System.getenv("DB_PASSWORD");
        String password = envPass != null ? envPass : props.getProperty("db.password", "");
        int serverPort = parsePort(firstNonBlank(System.getenv("PORT"), props.getProperty("server.port")), DEFAULT_SERVER_PORT, "server.port");

        String adminEmail = System.getenv("ADMIN_EMAIL");
        if (adminEmail != null) adminEmail = adminEmail.trim();
        String adminPassword = System.getenv("ADMIN_PASSWORD");
        boolean onlineMode = !hasFile
                || (adminEmail != null && !adminEmail.isEmpty())
                || "true".equalsIgnoreCase(System.getenv("RENDER"));

        String tessExe = firstNonBlank(
                System.getenv("TF_TESSERACT_PATH"),
                props.getProperty("ocr.tesseract.path"),
                DEFAULT_TESSERACT_PATH
        );
        String tessData = firstNonBlank(
                System.getenv("TF_TESSDATA_PATH"),
                props.getProperty("ocr.tessdata.path"),
                DEFAULT_TESSDATA_PATH
        );

        if (username.isEmpty()) {
            throw new IllegalStateException("Database username is missing (set db.username in config/db.properties or DB_USER env var).");
        }
        if (!dbName.matches("[a-zA-Z0-9_]+")) {
            throw new IllegalStateException("db.name contains invalid characters.");
        }
        return new ConfigUtil(host, port, dbName, username, password, serverPort,
                sslEnabled, onlineMode, adminEmail, adminPassword, tessExe, tessData);
    }

    public static void save(ConfigUtil config) {
        Path path = resolveConfigPath();
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Properties props = new Properties();
            props.setProperty("db.host", config.getHost());
            props.setProperty("db.port", String.valueOf(config.getPort()));
            props.setProperty("db.name", config.getDbName());
            props.setProperty("db.username", config.getUsername());
            props.setProperty("db.password", config.getPassword());
            props.setProperty("server.port", String.valueOf(config.getServerPort()));
            if (config.getTesseractPath() != null && !config.getTesseractPath().isBlank()) {
                props.setProperty("ocr.tesseract.path", config.getTesseractPath());
            }
            if (config.getTessdataPath() != null && !config.getTessdataPath().isBlank()) {
                props.setProperty("ocr.tessdata.path", config.getTessdataPath());
            }
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "Traffic Fine Management System - Local DB Configuration (do not commit)");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Unable to save config/db.properties: " + e.getMessage(), e);
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return "";
    }

    private static String trimOrDefault(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }
        return value.trim();
    }

    private static int parsePort(String raw, int fallback, String key) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            int p = Integer.parseInt(raw.trim());
            if (p < 1 || p > 65535) {
                throw new IllegalStateException(key + " must be between 1 and 65535.");
            }
            return p;
        } catch (NumberFormatException e) {
            throw new IllegalStateException(key + " must be a valid port number.");
        }
    }
}
