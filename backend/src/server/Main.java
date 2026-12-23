package server;

import dao.ConnectionFactory;
import dao.DatabaseInitializer;
import util.ConfigUtil;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.util.Enumeration;

/**
 * Entry point for the Traffic Fine Management System backend server.
 *
 * Modes:
 *   --check-db : validates config/db.properties and MySQL connectivity
 *   --setup-db : tests credentials from TF_DB_* env vars and writes config/db.properties
 *   (default)  : initializes database idempotently and starts HTTP server on localhost:8080
 */
public class Main {
    public static void main(String[] args) {
        if (args.length > 0 && "--check-db".equals(args[0])) {
            System.exit(runCheckDb());
        }
        if (args.length > 0 && "--setup-db".equals(args[0])) {
            System.exit(runSetupDb());
        }
        runServer();
    }

    private static int runCheckDb() {
        if (!ConfigUtil.exists()) {
            System.out.println("Database configuration not found (first-time setup required).");
            return 2;
        }
        try {
            ConfigUtil cfg = ConfigUtil.load();
            String error = ConnectionFactory.testConnection(
                    cfg.getHost(), cfg.getPort(), cfg.getUsername(), cfg.getPassword()
            );
            if (error != null) {
                System.err.println(error);
                return 1;
            }
            System.out.println("Database connection verified (" + cfg.getHost() + ":" + cfg.getPort() + ").");
            return 0;
        } catch (Exception e) {
            System.err.println("Invalid config/db.properties: " + e.getMessage());
            return 1;
        }
    }

    private static int runSetupDb() {
        String host = envOrDefault("TF_DB_HOST", "localhost");
        String portRaw = envOrDefault("TF_DB_PORT", String.valueOf(ConfigUtil.DEFAULT_DB_PORT));
        String user = envOrDefault("TF_DB_USER", "");
        String pass = System.getenv("TF_DB_PASS");
        if (pass == null) {
            pass = "";
        }

        if (user.isEmpty()) {
            System.err.println("MySQL username cannot be empty.");
            return 1;
        }

        int port;
        try {
            port = Integer.parseInt(portRaw);
            if (port < 1 || port > 65535) {
                throw new NumberFormatException("out of range");
            }
        } catch (NumberFormatException e) {
            System.err.println("Invalid port number: " + portRaw);
            return 1;
        }

        String error = ConnectionFactory.testConnection(host, port, user, pass);
        if (error != null) {
            System.err.println(error);
            return 1;
        }

        ConfigUtil cfg = new ConfigUtil(
                host, port, ConfigUtil.DEFAULT_DB_NAME, user, pass, ConfigUtil.DEFAULT_SERVER_PORT
        );
        ConfigUtil.save(cfg);
        System.out.println("MySQL connection successful. Saved configuration to config/db.properties.");
        return 0;
    }

    private static void runServer() {
        ConfigUtil cfg = null;
        try {
            cfg = ConfigUtil.load();
            ConnectionFactory factory = new ConnectionFactory(cfg);
            DatabaseInitializer initializer = new DatabaseInitializer(factory);

            System.out.println("Initializing database '" + cfg.getDbName() + "'...");
            initializer.initialize();
            System.out.println("Database ready (schema, indexes, and seed data verified).");

            Path frontendRoot = Paths.get("frontend").toAbsolutePath().normalize();
            AppServer appServer = new AppServer(cfg.getServerPort(), frontendRoot, factory, initializer);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("Shutting down server...");
                appServer.stop();
            }));

            appServer.start();
            System.out.println("Traffic Fine Management System running at:");
            System.out.println("  Local: http://localhost:" + cfg.getServerPort());
            printLanAddresses(cfg.getServerPort());
            System.out.println("  OCR:   " + cfg.getTesseractPath() + " (tessdata: " + cfg.getTessdataPath() + ")");
            System.out.println("  (Tip: For ESP32-CAM uploads over Wi-Fi, allow TCP port " + cfg.getServerPort() + " in Windows Firewall.)");
        } catch (SQLException e) {
            String host = cfg != null ? cfg.getHost() : "localhost";
            int port = cfg != null ? cfg.getPort() : ConfigUtil.DEFAULT_DB_PORT;
            System.err.println("Database initialization failed: " + ConnectionFactory.toFriendlyMessage(e, host, port));
            System.exit(1);
        } catch (Exception e) {
            System.err.println("Failed to start server: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void printLanAddresses(int port) {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && !addr.isLinkLocalAddress()) {
                        System.out.println("  LAN (" + ni.getDisplayName() + "): http://" + addr.getHostAddress() + ":" + port);
                    }
                }
            }
        } catch (Exception ignored) {
            // Non-fatal informational output
        }
    }

    private static String envOrDefault(String key, String fallback) {
        String val = System.getenv(key);
        return (val == null || val.trim().isEmpty()) ? fallback : val.trim();
    }
}
