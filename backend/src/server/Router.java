package server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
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
import util.AppException;
import util.HttpUtil;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Central dispatcher for /api/* routes with safe JSON error handling.
 */
public class Router implements HttpHandler {
    private static final Logger LOGGER = Logger.getLogger(Router.class.getName());
    private final HealthHandler healthHandler;
    private final AuthHandler authHandler;
    private final UserHandler userHandler;
    private final ViolationTypeHandler violationTypeHandler;
    private final VehicleHandler vehicleHandler;
    private final FineHandler fineHandler;
    private final PaymentHandler paymentHandler;
    private final ReportHandler reportHandler;
    private final IotDeviceHandler iotDeviceHandler;
    private final IotCaptureHandler iotCaptureHandler;
    private final NotificationHandler notificationHandler;

    public Router(HealthHandler healthHandler, AuthHandler authHandler,
                  UserHandler userHandler, ViolationTypeHandler violationTypeHandler,
                  VehicleHandler vehicleHandler, FineHandler fineHandler,
                  PaymentHandler paymentHandler, ReportHandler reportHandler,
                  IotDeviceHandler iotDeviceHandler, IotCaptureHandler iotCaptureHandler,
                  NotificationHandler notificationHandler) {
        this.healthHandler = healthHandler;
        this.authHandler = authHandler;
        this.userHandler = userHandler;
        this.violationTypeHandler = violationTypeHandler;
        this.vehicleHandler = vehicleHandler;
        this.fineHandler = fineHandler;
        this.paymentHandler = paymentHandler;
        this.reportHandler = reportHandler;
        this.iotDeviceHandler = iotDeviceHandler;
        this.iotCaptureHandler = iotCaptureHandler;
        this.notificationHandler = notificationHandler;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = normalizePath(exchange.getRequestURI().getPath());
        try {
            if ("/api/health".equals(path)) {
                healthHandler.handle(exchange);
                return;
            }
            if (path.startsWith("/api/auth/")) {
                authHandler.handle(exchange, path);
                return;
            }
            if (path.equals("/api/users/officers") || path.startsWith("/api/users/officers/")) {
                userHandler.handle(exchange, path);
                return;
            }
            if (path.equals("/api/violation-types") || path.startsWith("/api/violation-types/")) {
                violationTypeHandler.handle(exchange, path);
                return;
            }
            if (path.equals("/api/vehicles") || path.startsWith("/api/vehicles/")) {
                vehicleHandler.handle(exchange, path);
                return;
            }
            if (path.equals("/api/fines") || path.startsWith("/api/fines/")) {
                fineHandler.handle(exchange, path);
                return;
            }
            if (path.equals("/api/payments") || path.startsWith("/api/payments/")) {
                paymentHandler.handle(exchange, path);
                return;
            }
            if (path.startsWith("/api/reports/")) {
                reportHandler.handle(exchange, path);
                return;
            }
            if (path.equals("/api/devices") || path.startsWith("/api/devices/")) {
                iotDeviceHandler.handle(exchange, path);
                return;
            }
            if (path.startsWith("/api/iot/")) {
                iotCaptureHandler.handle(exchange, path);
                return;
            }
            if (path.equals("/api/notifications") || path.startsWith("/api/notifications/")) {
                notificationHandler.handle(exchange, path);
                return;
            }
            HttpUtil.sendError(exchange, 404, "API endpoint not found: " + path);
        } catch (AppException e) {
            if (e.getStatusCode() >= 500) {
                LOGGER.log(Level.SEVERE, "Server error handling " + exchange.getRequestMethod() + " " + path, e);
            }
            HttpUtil.sendError(exchange, e.getStatusCode(), e.getMessage());
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Unexpected error handling " + exchange.getRequestMethod() + " " + path, e);
            HttpUtil.sendError(exchange, 500, "An internal server error occurred.");
        }
    }

    private String normalizePath(String path) {
        if (path == null || path.isEmpty()) {
            return "/";
        }
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }
}
