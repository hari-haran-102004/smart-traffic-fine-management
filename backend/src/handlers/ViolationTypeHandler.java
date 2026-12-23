package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.PagedResult;
import model.User;
import model.ViolationType;
import services.AuthService;
import services.ViolationTypeService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/violation-types/* routes.
 * GET /api/violation-types is publicly readable for active entries (used on landing page).
 * All write operations require ADMIN role.
 */
public class ViolationTypeHandler {
    private static final Pattern ID_PATTERN = Pattern.compile("^/api/violation-types/(\\d+)$");
    private static final Pattern STATUS_PATTERN = Pattern.compile("^/api/violation-types/(\\d+)/status$");

    private final AuthHandler authHandler;
    private final AuthService authService;
    private final ViolationTypeService violationTypeService;

    public ViolationTypeHandler(AuthHandler authHandler, AuthService authService,
                                ViolationTypeService violationTypeService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.violationTypeService = violationTypeService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/violation-types".equals(path)) {
            if ("GET".equals(method)) {
                handleList(exchange);
                return;
            }
            if ("POST".equals(method)) {
                User admin = requireAdmin(exchange);
                if (admin != null) handleCreate(exchange);
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or POST.");
        }

        Matcher idMatcher = ID_PATTERN.matcher(path);
        if (idMatcher.matches()) {
            long id = Long.parseLong(idMatcher.group(1));
            if ("GET".equals(method)) {
                User user = authHandler.requireAuth(exchange, false);
                boolean allowInactive = "ADMIN".equals(user.getRole());
                HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                        "violationType", violationTypeService.getById(id, allowInactive).toMap()
                ));
                return;
            }
            if ("PUT".equals(method)) {
                requireAdmin(exchange);
                handleUpdate(exchange, id);
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or PUT.");
        }

        Matcher statusMatcher = STATUS_PATTERN.matcher(path);
        if (statusMatcher.matches()) {
            if (!"PATCH".equals(method)) {
                throw AppException.badRequest("Method not allowed. Use PATCH.");
            }
            requireAdmin(exchange);
            long id = Long.parseLong(statusMatcher.group(1));
            handleStatus(exchange, id);
            return;
        }

        throw AppException.notFound("API endpoint not found: " + path);
    }

    private User requireAdmin(HttpExchange exchange) {
        User user = authHandler.requireAuth(exchange, false);
        authService.requireRole(user, "ADMIN");
        return user;
    }

    private void handleList(HttpExchange exchange) throws IOException {
        Map<String, String> q = HttpUtil.parseQueryParams(exchange);
        String search = q.get("search");
        int page = parseIntOrDefault(q.get("page"), 1);
        int pageSize = parseIntOrDefault(q.get("pageSize"), 50);

        boolean isAdmin = false;
        String token = AuthHandler.extractSessionToken(exchange);
        if (token != null) {
            try {
                User u = authService.authenticate(token, false);
                isAdmin = "ADMIN".equals(u.getRole());
            } catch (AppException ignored) {
                // Public active-only fallback for expired/invalid cookies on public GET
            }
        }

        Boolean activeFilter = Boolean.TRUE;
        if (isAdmin) {
            String activeParam = q.get("active");
            if (activeParam != null && !activeParam.isBlank()) {
                if ("all".equalsIgnoreCase(activeParam)) {
                    activeFilter = null;
                } else if ("true".equalsIgnoreCase(activeParam)) {
                    activeFilter = Boolean.TRUE;
                } else if ("false".equalsIgnoreCase(activeParam)) {
                    activeFilter = Boolean.FALSE;
                } else {
                    throw AppException.badRequest("Invalid 'active' filter value.");
                }
            } else if ("true".equalsIgnoreCase(q.get("includeInactive"))) {
                activeFilter = null;
            }
        }

        PagedResult<ViolationType> result = violationTypeService.list(search, activeFilter, page, pageSize);
        List<Map<String, Object>> serialized = result.items().stream().map(ViolationType::toMap).toList();
        HttpUtil.sendJson(exchange, 200, result.toMap(serialized));
    }

    private void handleCreate(HttpExchange exchange) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        ViolationType created = violationTypeService.create(
                JsonUtil.getString(body, "code"),
                JsonUtil.getString(body, "name"),
                JsonUtil.getString(body, "description"),
                JsonUtil.getBigDecimal(body, "fineAmount")
        );
        HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                "violationType", created.toMap(),
                "message", "Violation type created successfully."
        ));
    }

    private void handleUpdate(HttpExchange exchange, long id) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        ViolationType updated = violationTypeService.update(
                id,
                JsonUtil.getString(body, "code"),
                JsonUtil.getString(body, "name"),
                JsonUtil.getString(body, "description"),
                JsonUtil.getBigDecimal(body, "fineAmount")
        );
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                "violationType", updated.toMap(),
                "message", "Violation type updated. Existing issued fines keep their original amount."
        ));
    }

    private void handleStatus(HttpExchange exchange, long id) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        Boolean active = JsonUtil.getBoolean(body, "active");
        if (active == null) {
            throw AppException.badRequest("Field 'active' (boolean) is required.");
        }
        ViolationType updated = violationTypeService.setActive(id, active);
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                "violationType", updated.toMap(),
                "message", active ? "Violation type reactivated." : "Violation type deactivated."
        ));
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
