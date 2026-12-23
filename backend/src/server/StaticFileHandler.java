package server;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import util.HttpUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/**
 * Serves static files from /frontend with strict path traversal protection.
 */
public class StaticFileHandler implements HttpHandler {
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            ".html", ".css", ".js", ".mjs", ".svg", ".png", ".jpg", ".jpeg", ".webp", ".ico", ".json"
    );

    private static final Map<String, String> MIME_TYPES = Map.ofEntries(
            Map.entry(".html", "text/html; charset=UTF-8"),
            Map.entry(".css", "text/css; charset=UTF-8"),
            Map.entry(".js", "application/javascript; charset=UTF-8"),
            Map.entry(".mjs", "application/javascript; charset=UTF-8"),
            Map.entry(".json", "application/json; charset=UTF-8"),
            Map.entry(".svg", "image/svg+xml"),
            Map.entry(".png", "image/png"),
            Map.entry(".jpg", "image/jpeg"),
            Map.entry(".jpeg", "image/jpeg"),
            Map.entry(".webp", "image/webp"),
            Map.entry(".ico", "image/x-icon")
    );

    private final Path frontendRoot;

    public StaticFileHandler(Path frontendRoot) {
        this.frontendRoot = frontendRoot.toAbsolutePath().normalize();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            HttpUtil.sendError(exchange, 405, "Method not allowed.");
            return;
        }

        String rawPath = exchange.getRequestURI().getRawPath();
        if (rawPath == null || rawPath.isEmpty()) {
            rawPath = "/";
        }

        String decoded;
        try {
            decoded = URLDecoder.decode(rawPath, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            HttpUtil.sendError(exchange, 400, "Invalid request path.");
            return;
        }

        // Reject null bytes, backslashes, or explicit parent traversal segments
        if (decoded.indexOf('\0') >= 0 || decoded.indexOf('\\') >= 0 || containsTraversalSegment(decoded)
                || rawPath.toLowerCase().contains("%2e") || rawPath.toLowerCase().contains("%5c")) {
            HttpUtil.sendError(exchange, 403, "Forbidden path.");
            return;
        }

        String relative = decoded.equals("/") ? "index.html" : decoded.replaceFirst("^/+", "");
        if (relative.endsWith("/")) {
            relative = relative + "index.html";
        }

        Path candidate = frontendRoot.resolve(relative).normalize();
        if (!candidate.startsWith(frontendRoot)) {
            HttpUtil.sendError(exchange, 403, "Forbidden path.");
            return;
        }

        if (!Files.exists(candidate) || !Files.isRegularFile(candidate)) {
            HttpUtil.sendError(exchange, 404, "Resource not found.");
            return;
        }

        // Confirm real canonical path stays inside frontendRoot (blocks symlink escapes)
        Path realRoot = frontendRoot.toRealPath();
        Path realFile = candidate.toRealPath();
        if (!realFile.startsWith(realRoot)) {
            HttpUtil.sendError(exchange, 403, "Forbidden path.");
            return;
        }

        String ext = getExtension(realFile.getFileName().toString());
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            HttpUtil.sendError(exchange, 403, "File type not allowed.");
            return;
        }

        byte[] bytes = Files.readAllBytes(realFile);
        Headers headers = exchange.getResponseHeaders();
        HttpUtil.addSecurityHeaders(headers);
        headers.set("Content-Type", MIME_TYPES.getOrDefault(ext, "application/octet-stream"));
        headers.set("Cache-Control", ".html".equals(ext) ? "no-cache" : "public, max-age=300");

        if ("HEAD".equalsIgnoreCase(method)) {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private boolean containsTraversalSegment(String path) {
        for (String segment : path.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private String getExtension(String fileName) {
        int idx = fileName.lastIndexOf('.');
        return idx >= 0 ? fileName.substring(idx).toLowerCase() : "";
    }
}
