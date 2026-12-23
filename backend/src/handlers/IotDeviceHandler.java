package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.IotDevice;
import model.User;
import services.AuthService;
import services.IotDeviceService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/devices/* routes.
 * GET /api/devices is available to ADMIN (all) and OFFICER (active only, for Camera Simulator).
 * All write routes require ADMIN role.
 */
public class IotDeviceHandler {
    private static final Pattern DEVICE_ID = Pattern.compile("^/api/devices/(\\d+)$");
    private static final Pattern DEVICE_STATUS = Pattern.compile("^/api/devices/(\\d+)/status$");
    private static final Pattern DEVICE_ROTATE = Pattern.compile("^/api/devices/(\\d+)/rotate-key$");

    private final AuthHandler authHandler;
    private final AuthService authService;
    private final IotDeviceService deviceService;

    public IotDeviceHandler(AuthHandler authHandler, AuthService authService, IotDeviceService deviceService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.deviceService = deviceService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        User user = authHandler.requireAuth(exchange, false);
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/devices".equals(path)) {
            if ("GET".equals(method)) {
                authService.requireRole(user, "ADMIN", "OFFICER");
                boolean activeOnly = !"ADMIN".equals(user.getRole());
                List<Map<String, Object>> items = deviceService.listDevices(activeOnly)
                        .stream().map(IotDevice::toPublicMap).toList();
                HttpUtil.sendJson(exchange, 200, JsonUtil.obj("items", items));
                return;
            }
            if ("POST".equals(method)) {
                authService.requireRole(user, "ADMIN");
                Map<String, Object> body = HttpUtil.readJsonBody(exchange);
                IotDeviceService.DeviceWithKey created = deviceService.registerDevice(
                        JsonUtil.getString(body, "name"),
                        JsonUtil.getString(body, "location"),
                        JsonUtil.getLong(body, "defaultViolationTypeId")
                );
                HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                        "device", created.device().toPublicMap(),
                        "apiKey", created.plainApiKey(),
                        "message", "Device registered. Copy the API key now — it will not be shown again."
                ));
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or POST.");
        }

        Matcher idMatcher = DEVICE_ID.matcher(path);
        if (idMatcher.matches()) {
            authService.requireRole(user, "ADMIN");
            long id = Long.parseLong(idMatcher.group(1));
            if ("PUT".equals(method)) {
                Map<String, Object> body = HttpUtil.readJsonBody(exchange);
                IotDevice updated = deviceService.updateDevice(
                        id,
                        JsonUtil.getString(body, "name"),
                        JsonUtil.getString(body, "location"),
                        JsonUtil.getLong(body, "defaultViolationTypeId")
                );
                HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                        "device", updated.toPublicMap(),
                        "message", "Device updated successfully."
                ));
                return;
            }
            throw AppException.badRequest("Method not allowed. Use PUT.");
        }

        Matcher statusMatcher = DEVICE_STATUS.matcher(path);
        if (statusMatcher.matches()) {
            authService.requireRole(user, "ADMIN");
            if (!"PATCH".equals(method)) throw AppException.badRequest("Method not allowed. Use PATCH.");
            long id = Long.parseLong(statusMatcher.group(1));
            Map<String, Object> body = HttpUtil.readJsonBody(exchange);
            Boolean active = JsonUtil.getBoolean(body, "active");
            if (active == null) throw AppException.badRequest("Field 'active' (boolean) is required.");
            IotDevice updated = deviceService.setDeviceActive(id, active);
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "device", updated.toPublicMap(),
                    "message", active ? "Device activated." : "Device deactivated."
            ));
            return;
        }

        Matcher rotateMatcher = DEVICE_ROTATE.matcher(path);
        if (rotateMatcher.matches()) {
            authService.requireRole(user, "ADMIN");
            if (!"POST".equals(method)) throw AppException.badRequest("Method not allowed. Use POST.");
            long id = Long.parseLong(rotateMatcher.group(1));
            IotDeviceService.DeviceWithKey rotated = deviceService.rotateDeviceKey(id);
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "device", rotated.device().toPublicMap(),
                    "apiKey", rotated.plainApiKey(),
                    "message", "API key rotated. Copy the new key now — the previous key no longer works."
            ));
            return;
        }

        throw AppException.notFound("API endpoint not found: " + path);
    }
}
