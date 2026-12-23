package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.User;
import services.NotificationService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/notifications/* routes for the currently authenticated user.
 */
public class NotificationHandler {
    private static final Pattern READ_ONE = Pattern.compile("^/api/notifications/(\\d+)/read$");

    private final AuthHandler authHandler;
    private final NotificationService notificationService;

    public NotificationHandler(AuthHandler authHandler, NotificationService notificationService) {
        this.authHandler = authHandler;
        this.notificationService = notificationService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        User user = authHandler.requireAuth(exchange, false);
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/notifications".equals(path)) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            String limitRaw = HttpUtil.parseQueryParams(exchange).get("limit");
            int limit = 20;
            if (limitRaw != null && !limitRaw.isBlank()) {
                try {
                    limit = Integer.parseInt(limitRaw.trim());
                } catch (NumberFormatException e) {
                    throw AppException.badRequest("Parameter 'limit' must be an integer.");
                }
            }
            HttpUtil.sendJson(exchange, 200, notificationService.listForUser(user.getId(), limit));
            return;
        }

        if ("/api/notifications/read-all".equals(path)) {
            if (!"PATCH".equals(method)) throw AppException.badRequest("Method not allowed. Use PATCH.");
            int count = notificationService.markAllRead(user.getId());
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj("updatedCount", count, "message", "All notifications marked as read."));
            return;
        }

        Matcher readMatcher = READ_ONE.matcher(path);
        if (readMatcher.matches()) {
            if (!"PATCH".equals(method)) throw AppException.badRequest("Method not allowed. Use PATCH.");
            long id = Long.parseLong(readMatcher.group(1));
            notificationService.markRead(id, user.getId());
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj("message", "Notification marked as read."));
            return;
        }

        throw AppException.notFound("API endpoint not found: " + path);
    }
}
