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
    private final String tesseractPath;
    private final String tessdataPath;

    public ConfigUtil(String host, int port, String dbName, String username, String password, int serverPort) {
        this(host, port, dbName, username, password, serverPort, DEFAULT_TESSERACT_PATH, DEFAULT_TESSDATA_PATH);
    }

    public ConfigUtil(String host, int port, String dbName, String username, String password, int serverPort,
                      String tesseractPath, String tessdataPath) {
        this.host = host;
        this.port = port;
        this.dbName = dbName;
        this.username = username;
        this.password = password;
        this.serverPort = serverPort;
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
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("Configuration file not found: " + path);
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read config/db.properties: " + e.getMessage(), e);
        }

        String host = trimOrDefault(props.getProperty("db.host"), "localhost");
        int port = parsePort(props.getProperty("db.port"), DEFAULT_DB_PORT, "db.port");
        String dbName = trimOrDefault(props.getProperty("db.name"), DEFAULT_DB_NAME);
        String username = props.getProperty("db.username", "").trim();
        String password = props.getProperty("db.password", "");
        int serverPort = parsePort(props.getProperty("server.port"), DEFAULT_SERVER_PORT, "server.port");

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
            throw new IllegalStateException("db.username is missing in config/db.properties.");
        }
        if (!dbName.matches("[a-zA-Z0-9_]+")) {
            throw new IllegalStateException("db.name contains invalid characters.");
        }
        return new ConfigUtil(host, port, dbName, username, password, serverPort, tessExe, tessData);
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
