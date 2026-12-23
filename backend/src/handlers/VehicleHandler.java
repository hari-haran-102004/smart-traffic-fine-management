package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.Fine;
import model.PagedResult;
import model.User;
import model.Vehicle;
import services.AuthService;
import services.VehicleService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/vehicles/* routes.
 */
public class VehicleHandler {
    private static final Pattern VEHICLE_ID = Pattern.compile("^/api/vehicles/(\\d+)$");
    private static final Pattern VEHICLE_FINES = Pattern.compile("^/api/vehicles/(\\d+)/fines$");

    private final AuthHandler authHandler;
    private final AuthService authService;
    private final VehicleService vehicleService;

    public VehicleHandler(AuthHandler authHandler, AuthService authService, VehicleService vehicleService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.vehicleService = vehicleService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        User user = authHandler.requireAuth(exchange, false);
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/vehicles".equals(path)) {
            if ("GET".equals(method)) {
                Map<String, String> q = HttpUtil.parseQueryParams(exchange);
                int page = parseIntOrDefault(q.get("page"), 1);
                int pageSize = parseIntOrDefault(q.get("pageSize"), 20);
                PagedResult<Vehicle> result = vehicleService.listVehicles(user, q.get("search"), page, pageSize);
                List<Map<String, Object>> serialized = result.items().stream().map(Vehicle::toMap).toList();
                HttpUtil.sendJson(exchange, 200, result.toMap(serialized));
                return;
            }
            if ("POST".equals(method)) {
                authService.requireRole(user, "ADMIN", "OFFICER");
                Map<String, Object> body = HttpUtil.readJsonBody(exchange);
                Vehicle created = vehicleService.registerVehicle(
                        JsonUtil.getString(body, "vehicleNumber"),
                        JsonUtil.getString(body, "ownerName"),
                        JsonUtil.getString(body, "ownerPhone"),
                        JsonUtil.getString(body, "vehicleType"),
                        JsonUtil.getString(body, "model")
                );
                HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                        "vehicle", created.toMap(),
                        "message", "Vehicle registered successfully."
                ));
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or POST.");
        }

        if ("/api/vehicles/lookup".equals(path)) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            authService.requireRole(user, "ADMIN", "OFFICER");
            String plate = HttpUtil.parseQueryParams(exchange).get("vehicleNumber");
            HttpUtil.sendJson(exchange, 200, vehicleService.lookupByVehicleNumber(plate));
            return;
        }

        if ("/api/vehicles/link".equals(path)) {
            if (!"POST".equals(method)) throw AppException.badRequest("Method not allowed. Use POST.");
            authService.requireRole(user, "OWNER");
            Map<String, Object> body = HttpUtil.readJsonBody(exchange);
            Vehicle linked = vehicleService.linkVehicleByPhone(user, JsonUtil.getString(body, "vehicleNumber"));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "vehicle", linked.toMap(),
                    "message", "Vehicle " + linked.getVehicleNumber() + " linked to your account."
            ));
            return;
        }

        Matcher finesMatcher = VEHICLE_FINES.matcher(path);
        if (finesMatcher.matches()) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            long id = Long.parseLong(finesMatcher.group(1));
            List<Fine> fines = vehicleService.getVehicleFines(user, id);
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "items", fines.stream().map(Fine::toMap).toList(),
                    "totalItems", fines.size()
            ));
            return;
        }

        Matcher idMatcher = VEHICLE_ID.matcher(path);
        if (idMatcher.matches()) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            long id = Long.parseLong(idMatcher.group(1));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj("vehicle", vehicleService.getVehicleById(user, id).toMap()));
            return;
        }

        throw AppException.notFound("API endpoint not found: " + path);
    }

    private int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw AppException.badRequest("Pagination parameters must be integers.");
        }
    }
}
