package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.PagedResult;
import model.User;
import services.AuthService;
import services.UserService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/users/officers/* routes (ADMIN only).
 */
public class UserHandler {
    private static final Pattern OFFICER_ID = Pattern.compile("^/api/users/officers/(\\d+)$");
    private static final Pattern OFFICER_STATUS = Pattern.compile("^/api/users/officers/(\\d+)/status$");

    private final AuthHandler authHandler;
    private final AuthService authService;
    private final UserService userService;

    public UserHandler(AuthHandler authHandler, AuthService authService, UserService userService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.userService = userService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        User currentUser = authHandler.requireAuth(exchange, false);
        authService.requireRole(currentUser, "ADMIN");

        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/users/officers".equals(path)) {
            if ("GET".equals(method)) {
                handleList(exchange);
                return;
            }
            if ("POST".equals(method)) {
                handleCreate(exchange);
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or POST.");
        }

        Matcher idMatcher = OFFICER_ID.matcher(path);
        if (idMatcher.matches()) {
            long id = Long.parseLong(idMatcher.group(1));
            if ("GET".equals(method)) {
                HttpUtil.sendJson(exchange, 200, JsonUtil.obj("officer", userService.getOfficerById(id).toPublicMap()));
                return;
            }
            if ("PUT".equals(method)) {
                handleUpdate(exchange, id);
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or PUT.");
        }

        Matcher statusMatcher = OFFICER_STATUS.matcher(path);
        if (statusMatcher.matches()) {
            if (!"PATCH".equals(method)) {
                throw AppException.badRequest("Method not allowed. Use PATCH.");
            }
            long id = Long.parseLong(statusMatcher.group(1));
            handleStatus(exchange, id);
            return;
        }

        throw AppException.notFound("API endpoint not found: " + path);
    }

    private void handleList(HttpExchange exchange) throws IOException {
        Map<String, String> q = HttpUtil.parseQueryParams(exchange);
        String search = q.get("search");
        Boolean active = parseOptionalBool(q.get("active"));
        int page = parseIntOrDefault(q.get("page"), 1);
        int pageSize = parseIntOrDefault(q.get("pageSize"), 10);

        PagedResult<User> result = userService.listOfficers(search, active, page, pageSize);
        List<Map<String, Object>> serialized = result.items().stream().map(User::toPublicMap).toList();
        HttpUtil.sendJson(exchange, 200, result.toMap(serialized));
    }

    private void handleCreate(HttpExchange exchange) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        User created = userService.createOfficer(
                JsonUtil.getString(body, "fullName"),
                JsonUtil.getString(body, "email"),
                JsonUtil.getString(body, "phone"),
                JsonUtil.getString(body, "badgeNumber"),
                JsonUtil.getString(body, "password")
        );
        HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                "officer", created.toPublicMap(),
                "message", "Officer created. They will be prompted to change password on first login."
        ));
    }

    private void handleUpdate(HttpExchange exchange, long id) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        User updated = userService.updateOfficer(
                id,
                JsonUtil.getString(body, "fullName"),
                JsonUtil.getString(body, "email"),
                JsonUtil.getString(body, "phone"),
                JsonUtil.getString(body, "badgeNumber")
        );
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                "officer", updated.toPublicMap(),
                "message", "Officer updated successfully."
        ));
    }

    private void handleStatus(HttpExchange exchange, long id) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        Boolean active = JsonUtil.getBoolean(body, "active");
        if (active == null) {
            throw AppException.badRequest("Field 'active' (boolean) is required.");
        }
        User updated = userService.setOfficerActive(id, active);
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                "officer", updated.toPublicMap(),
                "message", active ? "Officer reactivated." : "Officer deactivated and signed out."
        ));
    }

    private Boolean parseOptionalBool(String raw) {
        if (raw == null || raw.isBlank() || "all".equalsIgnoreCase(raw)) return null;
        if ("true".equalsIgnoreCase(raw)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(raw)) return Boolean.FALSE;
        throw AppException.badRequest("Invalid 'active' filter value.");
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
