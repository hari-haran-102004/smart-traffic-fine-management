package server;

import com.sun.net.httpserver.HttpServer;
import dao.ConnectionFactory;
import dao.DatabaseInitializer;
import dao.FineDao;
import dao.IotCaptureDao;
import dao.IotDeviceDao;
import dao.NotificationDao;
import dao.PaymentDao;
import dao.ReportDao;
import dao.UserDao;
import dao.VehicleDao;
import dao.ViolationTypeDao;
import handlers.AuthHandler;
import handlers.FineHandler;
import handlers.HealthHandler;
import handlers.IotCaptureHandler;
import handlers.IotDeviceHandler;
import handlers.NotificationHandler;
import handlers.PaymentHandler;
import handlers.ReportHandler;
import handlers.UserHandler;
import handlers.VehicleHandler;
import handlers.ViolationTypeHandler;
import services.AuthService;
import services.FineService;
import services.HealthService;
import services.IotCaptureService;
import services.IotDeviceService;
import services.NotificationService;
import services.PaymentService;
import services.ReportService;
import services.TesseractOcrService;
import services.UserService;
import services.VehicleService;
import services.ViolationTypeService;
import util.SessionManager;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Configures and runs the embedded com.sun.net.httpserver.HttpServer.
 */
public class AppServer {
    private final int port;
    private final Path frontendRoot;
    private final ConnectionFactory connectionFactory;
    private final DatabaseInitializer dbInitializer;
    private HttpServer server;
    private ExecutorService executor;

    public AppServer(int port, Path frontendRoot, ConnectionFactory connectionFactory,
                     DatabaseInitializer dbInitializer) {
        this.port = port;
        this.frontendRoot = frontendRoot;
        this.connectionFactory = connectionFactory;
        this.dbInitializer = dbInitializer;
    }

    public void start() throws IOException {
        SessionManager sessionManager = new SessionManager();

        // DAOs
        UserDao userDao = new UserDao(connectionFactory);
        ViolationTypeDao violationTypeDao = new ViolationTypeDao(connectionFactory);
        VehicleDao vehicleDao = new VehicleDao(connectionFactory);
        FineDao fineDao = new FineDao(connectionFactory);
        PaymentDao paymentDao = new PaymentDao(connectionFactory);
        ReportDao reportDao = new ReportDao(connectionFactory);
        IotDeviceDao iotDeviceDao = new IotDeviceDao(connectionFactory);
        IotCaptureDao iotCaptureDao = new IotCaptureDao(connectionFactory);
        NotificationDao notificationDao = new NotificationDao(connectionFactory);

        // Services
        HealthService healthService = new HealthService(dbInitializer);
        AuthService authService = new AuthService(userDao, sessionManager);
        UserService userService = new UserService(userDao, sessionManager);
        ViolationTypeService violationTypeService = new ViolationTypeService(violationTypeDao);
        VehicleService vehicleService = new VehicleService(vehicleDao, fineDao);
        FineService fineService = new FineService(fineDao, vehicleDao, violationTypeDao);
        PaymentService paymentService = new PaymentService(paymentDao);
        ReportService reportService = new ReportService(reportDao);
        IotDeviceService iotDeviceService = new IotDeviceService(iotDeviceDao, violationTypeDao);
        TesseractOcrService ocrService = new TesseractOcrService(connectionFactory.getConfig());
        IotCaptureService iotCaptureService = new IotCaptureService(
                iotCaptureDao, iotDeviceDao, violationTypeDao, iotDeviceService, ocrService
        );
        NotificationService notificationService = new NotificationService(notificationDao);

        // Handlers
        HealthHandler healthHandler = new HealthHandler(healthService);
        AuthHandler authHandler = new AuthHandler(authService);
        UserHandler userHandler = new UserHandler(authHandler, authService, userService);
        ViolationTypeHandler violationTypeHandler = new ViolationTypeHandler(authHandler, authService, violationTypeService);
        VehicleHandler vehicleHandler = new VehicleHandler(authHandler, authService, vehicleService);
        FineHandler fineHandler = new FineHandler(authHandler, authService, fineService);
        PaymentHandler paymentHandler = new PaymentHandler(authHandler, authService, paymentService);
        ReportHandler reportHandler = new ReportHandler(authHandler, authService, reportService);
        IotDeviceHandler iotDeviceHandler = new IotDeviceHandler(authHandler, authService, iotDeviceService);
        IotCaptureHandler iotCaptureHandler = new IotCaptureHandler(authHandler, authService, iotCaptureService);
        NotificationHandler notificationHandler = new NotificationHandler(authHandler, notificationService);

        Router apiRouter = new Router(
                healthHandler, authHandler, userHandler, violationTypeHandler,
                vehicleHandler, fineHandler, paymentHandler, reportHandler,
                iotDeviceHandler, iotCaptureHandler, notificationHandler
        );
        StaticFileHandler staticHandler = new StaticFileHandler(frontendRoot);

        // Bind to 0.0.0.0 so LAN IoT devices (ESP32-CAM) can reach the server over Wi-Fi
        server = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);
        server.createContext("/api", apiRouter);
        server.createContext("/", staticHandler);

        executor = Executors.newFixedThreadPool(16);
        server.setExecutor(executor);
        server.start();
    }

    public void stop() {
        if (server != null) {
            server.stop(1);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    public ConnectionFactory getConnectionFactory() {
        return connectionFactory;
    }
}
