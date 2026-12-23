package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.PagedResult;
import model.PaymentReceipt;
import model.User;
import services.AuthService;
import services.PaymentService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/payments/* routes (simulated online payments and printable receipt lookups).
 */
public class PaymentHandler {
    private static final Pattern BY_FINE = Pattern.compile("^/api/payments/by-fine/(\\d+)$");
    private static final Pattern RECEIPT_BY_ID = Pattern.compile("^/api/payments/(\\d+)/receipt$");

    private final AuthHandler authHandler;
    private final AuthService authService;
    private final PaymentService paymentService;

    public PaymentHandler(AuthHandler authHandler, AuthService authService, PaymentService paymentService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.paymentService = paymentService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        User user = authHandler.requireAuth(exchange, false);
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/payments".equals(path)) {
            if ("POST".equals(method)) {
                authService.requireRole(user, "OWNER");
                Map<String, Object> body = HttpUtil.readJsonBody(exchange);
                PaymentReceipt receipt = paymentService.payFine(
                        user,
                        JsonUtil.getLong(body, "fineId"),
                        JsonUtil.getString(body, "method")
                );
                HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                        "receipt", receipt.toMap(),
                        "message", "Simulated payment completed. Receipt " + receipt.getReceiptNumber() + " generated."
                ));
                return;
            }
            if ("GET".equals(method)) {
                authService.requireRole(user, "ADMIN", "OWNER");
                Map<String, String> q = HttpUtil.parseQueryParams(exchange);
                int page = parseIntOrDefault(q.get("page"), 1);
                int pageSize = parseIntOrDefault(q.get("pageSize"), 10);
                PagedResult<PaymentReceipt> result = paymentService.listPayments(user, page, pageSize);
                List<Map<String, Object>> serialized = result.items().stream().map(PaymentReceipt::toMap).toList();
                HttpUtil.sendJson(exchange, 200, result.toMap(serialized));
                return;
            }
            throw AppException.badRequest("Method not allowed. Use GET or POST.");
        }

        Matcher byFineMatcher = BY_FINE.matcher(path);
        if (byFineMatcher.matches()) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            long fineId = Long.parseLong(byFineMatcher.group(1));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "receipt", paymentService.getReceiptByFineId(user, fineId).toMap()
            ));
            return;
        }

        Matcher receiptMatcher = RECEIPT_BY_ID.matcher(path);
        if (receiptMatcher.matches()) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            long paymentId = Long.parseLong(receiptMatcher.group(1));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "receipt", paymentService.getReceiptByPaymentId(user, paymentId).toMap()
            ));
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
