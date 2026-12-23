package handlers;

import com.sun.net.httpserver.HttpExchange;
import model.User;
import services.AuthService;
import util.AppException;
import util.HttpUtil;
import util.JsonUtil;
import util.SessionManager;

import java.io.IOException;
import java.util.Map;

/**
 * Handles /api/auth/* routes (register, login, logout, me, change-password).
 */
public class AuthHandler {
    private final AuthService authService;

    public AuthHandler(AuthService authService) {
        this.authService = authService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        switch (path) {
            case "/api/auth/register" -> {
                requireMethod(method, "POST");
                handleRegister(exchange);
            }
            case "/api/auth/login" -> {
                requireMethod(method, "POST");
                handleLogin(exchange);
            }
            case "/api/auth/logout" -> {
                requireMethod(method, "POST");
                handleLogout(exchange);
            }
            case "/api/auth/me" -> {
                requireMethod(method, "GET");
                handleMe(exchange);
            }
            case "/api/auth/change-password" -> {
                requireMethod(method, "POST");
                handleChangePassword(exchange);
            }
            default -> throw AppException.notFound("API endpoint not found: " + path);
        }
    }

    public User requireAuth(HttpExchange exchange, boolean allowWhenMustChangePassword) {
        return authService.authenticate(extractSessionToken(exchange), allowWhenMustChangePassword);
    }

    public static String extractSessionToken(HttpExchange exchange) {
        String bearer = HttpUtil.extractBearerToken(exchange);
        if (bearer != null) {
            return bearer;
        }
        return HttpUtil.parseCookies(exchange).get(SessionManager.COOKIE_NAME);
    }

    private void handleRegister(HttpExchange exchange) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        AuthService.AuthResult result = authService.registerOwner(
                JsonUtil.getString(body, "fullName"),
                JsonUtil.getString(body, "email"),
                JsonUtil.getString(body, "phone"),
                JsonUtil.getString(body, "password"),
                JsonUtil.getString(body, "confirmPassword")
        );
        setSessionCookie(exchange, result.session().token(), (int) SessionManager.SESSION_TTL.toSeconds());
        HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                "user", result.user().toPublicMap(),
                "token", result.session().token(),
                "message", "Account registered successfully."
        ));
    }

    private void handleLogin(HttpExchange exchange) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        AuthService.AuthResult result = authService.login(
                JsonUtil.getString(body, "email"),
                JsonUtil.getString(body, "password")
        );
        setSessionCookie(exchange, result.session().token(), (int) SessionManager.SESSION_TTL.toSeconds());
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                "user", result.user().toPublicMap(),
                "token", result.session().token()
        ));
    }

    private void handleLogout(HttpExchange exchange) throws IOException {
        String token = extractSessionToken(exchange);
        authService.logout(token);
        setSessionCookie(exchange, "", 0);
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj("message", "Signed out successfully."));
    }

    private void handleMe(HttpExchange exchange) throws IOException {
        User user = requireAuth(exchange, true);
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj("user", user.toPublicMap()));
    }

    private void handleChangePassword(HttpExchange exchange) throws IOException {
        User user = requireAuth(exchange, true);
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        User updated = authService.changePassword(
                user.getId(),
                JsonUtil.getString(body, "currentPassword"),
                JsonUtil.getString(body, "newPassword"),
                JsonUtil.getString(body, "confirmPassword")
        );
        HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                "user", updated.toPublicMap(),
                "message", "Password updated successfully."
        ));
    }

    private void setSessionCookie(HttpExchange exchange, String token, int maxAgeSeconds) {
        String cookie = SessionManager.COOKIE_NAME + "=" + token
                + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + maxAgeSeconds;
        exchange.getResponseHeaders().add("Set-Cookie", cookie);
    }

    private void requireMethod(String actual, String expected) {
        if (!expected.equals(actual)) {
            throw AppException.badRequest("Method not allowed. Use " + expected + ".");
        }
    }
}
