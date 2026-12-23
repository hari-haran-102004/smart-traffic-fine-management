package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.Fine;
import model.PagedResult;
import model.User;
import services.AuthService;
import services.FineService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/fines/* routes with role-based and ownership enforcement.
 */
public class FineHandler {
    private static final Pattern FINE_ID = Pattern.compile("^/api/fines/(\\d+)$");
    private static final Pattern FINE_CANCEL = Pattern.compile("^/api/fines/(\\d+)/cancel$");

    private final AuthHandler authHandler;
    private final AuthService authService;
    private final FineService fineService;

    public FineHandler(AuthHandler authHandler, AuthService authService, FineService fineService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.fineService = fineService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        User user = authHandler.requireAuth(exchange, false);
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/fines".equals(path)) {
            if ("GET".equals(method)) {
                handleList(exchange, user);
                return;
            }
            if ("POST".equals(method)) {
                authService.requireRole(user, "OFFICER");
                handleIssue(exchange, user);
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or POST.");
        }

        if ("/api/fines/summary".equals(path)) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            HttpUtil.sendJson(exchange, 200, fineService.getSummary(user));
            return;
        }

        Matcher cancelMatcher = FINE_CANCEL.matcher(path);
        if (cancelMatcher.matches()) {
            if (!"PATCH".equals(method)) throw AppException.badRequest("Method not allowed. Use PATCH.");
            authService.requireRole(user, "ADMIN");
            long id = Long.parseLong(cancelMatcher.group(1));
            Map<String, Object> body = HttpUtil.readJsonBody(exchange);
            Fine cancelled = fineService.cancelFine(user, id, JsonUtil.getString(body, "cancelReason"));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "fine", cancelled.toMap(),
                    "message", "Fine " + cancelled.getChallanNumber() + " has been cancelled."
            ));
            return;
        }

        Matcher idMatcher = FINE_ID.matcher(path);
        if (idMatcher.matches()) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            long id = Long.parseLong(idMatcher.group(1));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj("fine", fineService.getFineById(user, id).toMap()));
            return;
        }

        throw AppException.notFound("API endpoint not found: " + path);
    }

    private void handleList(HttpExchange exchange, User user) throws IOException {
        Map<String, String> q = HttpUtil.parseQueryParams(exchange);
        boolean overdueOnly = "true".equalsIgnoreCase(q.get("overdueOnly"));
        Long violationTypeId = parseOptionalLong(q.get("violationTypeId"), "violationTypeId");
        Long officerIdParam = parseOptionalLong(q.get("officerId"), "officerId");
        int page = parseIntOrDefault(q.get("page"), 1);
        int pageSize = parseIntOrDefault(q.get("pageSize"), 10);

        PagedResult<Fine> result = fineService.listFines(
                user, q.get("search"), q.get("status"), overdueOnly,
                q.get("from"), q.get("to"), violationTypeId, officerIdParam, page, pageSize
        );
        List<Map<String, Object>> serialized = result.items().stream().map(Fine::toMap).toList();
        HttpUtil.sendJson(exchange, 200, result.toMap(serialized));
    }

    private void handleIssue(HttpExchange exchange, User officer) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        Fine created = fineService.issueFine(
                officer,
                JsonUtil.getLong(body, "vehicleId"),
                JsonUtil.getString(body, "vehicleNumber"),
                JsonUtil.getLong(body, "violationTypeId"),
                JsonUtil.getString(body, "location"),
                JsonUtil.getString(body, "violationTime")
        );
        HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                "fine", created.toMap(),
                "message", "Challan " + created.getChallanNumber() + " issued successfully."
        ));
    }

    private Long parseOptionalLong(String raw, String field) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            throw AppException.badRequest("Parameter '" + field + "' must be an integer.");
        }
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
