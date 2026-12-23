package handlers;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import model.User;
import services.AuthService;
import services.ReportService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;

/**
 * Handles /api/reports/* routes (ADMIN only), including CSV downloads.
 */
public class ReportHandler {
    private final AuthHandler authHandler;
    private final AuthService authService;
    private final ReportService reportService;

    public ReportHandler(AuthHandler authHandler, AuthService authService, ReportService reportService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.reportService = reportService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        User user = authHandler.requireAuth(exchange, false);
        authService.requireRole(user, "ADMIN");

        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            throw AppException.badRequest("Method not allowed. Use GET.");
        }

        Map<String, String> q = HttpUtil.parseQueryParams(exchange);
        String from = q.get("from");
        String to = q.get("to");

        switch (path) {
            case "/api/reports/summary" ->
                    HttpUtil.sendJson(exchange, 200, reportService.getSummary(from, to));
            case "/api/reports/by-violation" ->
                    HttpUtil.sendJson(exchange, 200, JsonUtil.obj("items", reportService.getByViolation(from, to)));
            case "/api/reports/officer-activity" ->
                    HttpUtil.sendJson(exchange, 200, JsonUtil.obj("items", reportService.getOfficerActivity(from, to)));
            case "/api/reports/repeat-offenders" -> {
                int minFines = parseIntOrDefault(q.get("minFines"), 2);
                HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                        "minFines", minFines,
                        "items", reportService.getRepeatOffenders(from, to, minFines)
                ));
            }
            case "/api/reports/export" -> {
                int minFines = parseIntOrDefault(q.get("minFines"), 2);
                ReportService.CsvExport export = reportService.exportCsv(q.get("type"), from, to, minFines);
                Headers headers = exchange.getResponseHeaders();
                HttpUtil.addSecurityHeaders(headers);
                headers.set("Content-Type", "text/csv; charset=UTF-8");
                headers.set("Content-Disposition", "attachment; filename=\"" + export.filename() + "\"");
                headers.set("Cache-Control", "no-store");
                exchange.sendResponseHeaders(200, export.content().length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(export.content());
                }
            }
            default -> throw AppException.notFound("API endpoint not found: " + path);
        }
    }

    private int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw AppException.badRequest("Parameter must be an integer.");
        }
    }
}
