package handlers;

import com.sun.net.httpserver.HttpExchange;
import services.HealthService;
import util.AppException;
import util.HttpUtil;

import java.io.IOException;

/**
 * Handles GET /api/health.
 */
public class HealthHandler {
    private final HealthService healthService;

    public HealthHandler(HealthService healthService) {
        this.healthService = healthService;
    }

    public void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            throw AppException.badRequest("Method not allowed for /api/health. Use GET.");
        }
        HttpUtil.sendJson(exchange, 200, healthService.getHealthStatus());
    }
}
