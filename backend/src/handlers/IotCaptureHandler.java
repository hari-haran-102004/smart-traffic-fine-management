package handlers;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import model.IotCapture;
import model.PagedResult;
import model.User;
import services.AuthService;
import services.IotCaptureService;
import util.AppException;
import util.EvidenceStorageUtil;
import util.HttpUtil;
import util.JsonUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles /api/iot/* routes for ESP32-CAM capture ingestion, Camera Simulator,
 * capture queue listing, and strictly protected evidence photo serving.
 */
public class IotCaptureHandler {
    private static final Pattern CAPTURE_ID = Pattern.compile("^/api/iot/captures/(\\d+)$");
    private static final Pattern CAPTURE_IMAGE = Pattern.compile("^/api/iot/captures/(\\d+)/image$");
    private static final Pattern CAPTURE_OCR = Pattern.compile("^/api/iot/captures/(\\d+)/ocr$");
    private static final Pattern CAPTURE_APPROVE = Pattern.compile("^/api/iot/captures/(\\d+)/approve$");
    private static final Pattern CAPTURE_REJECT = Pattern.compile("^/api/iot/captures/(\\d+)/reject$");

    private final AuthHandler authHandler;
    private final AuthService authService;
    private final IotCaptureService captureService;

    public IotCaptureHandler(AuthHandler authHandler, AuthService authService, IotCaptureService captureService) {
        this.authHandler = authHandler;
        this.authService = authService;
        this.captureService = captureService;
    }

    public void handle(HttpExchange exchange, String path) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();

        // Device upload endpoint (authenticated by X-Device-Key, NOT user session)
        if ("/api/iot/captures".equals(path) && "POST".equals(method)) {
            handleDeviceUpload(exchange);
            return;
        }

        // Camera Simulator upload (ADMIN or OFFICER session)
        if ("/api/iot/simulator-upload".equals(path)) {
            if (!"POST".equals(method)) throw AppException.badRequest("Method not allowed. Use POST.");
            User user = authHandler.requireAuth(exchange, false);
            authService.requireRole(user, "ADMIN", "OFFICER");
            handleSimulatorUpload(exchange);
            return;
        }

        // Protected evidence photo endpoint (ADMIN, OFFICER, or linked OWNER)
        Matcher imgMatcher = CAPTURE_IMAGE.matcher(path);
        if (imgMatcher.matches()) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            User user = authHandler.requireAuth(exchange, false);
            long id = Long.parseLong(imgMatcher.group(1));
            IotCaptureService.EvidenceBinary bin = captureService.getEvidenceImage(user, id);
            Headers headers = exchange.getResponseHeaders();
            HttpUtil.addSecurityHeaders(headers);
            headers.set("Content-Type", bin.mimeType());
            headers.set("Cache-Control", "private, max-age=300");
            exchange.sendResponseHeaders(200, bin.bytes().length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bin.bytes());
            }
            return;
        }

        // Capture list (ADMIN or OFFICER)
        if ("/api/iot/captures".equals(path) && "GET".equals(method)) {
            User user = authHandler.requireAuth(exchange, false);
            authService.requireRole(user, "ADMIN", "OFFICER");
            Map<String, String> q = HttpUtil.parseQueryParams(exchange);
            Long deviceId = parseOptionalLong(q.get("deviceId"));
            int page = parseIntOrDefault(q.get("page"), 1);
            int pageSize = parseIntOrDefault(q.get("pageSize"), 10);
            PagedResult<IotCapture> result = captureService.listCaptures(q.get("status"), deviceId, q.get("search"), page, pageSize);
            List<Map<String, Object>> items = result.items().stream().map(IotCapture::toMap).toList();
            HttpUtil.sendJson(exchange, 200, result.toMap(items));
            return;
        }

        Matcher ocrMatcher = CAPTURE_OCR.matcher(path);
        if (ocrMatcher.matches()) {
            if (!"POST".equals(method)) throw AppException.badRequest("Method not allowed. Use POST.");
            User user = authHandler.requireAuth(exchange, false);
            authService.requireRole(user, "ADMIN", "OFFICER");
            long id = Long.parseLong(ocrMatcher.group(1));
            IotCapture updated = captureService.rerunOcr(id);
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "capture", updated.toMap(),
                    "message", "OCR completed with status: " + updated.toMap().get("ocrStatus")
            ));
            return;
        }

        Matcher approveMatcher = CAPTURE_APPROVE.matcher(path);
        if (approveMatcher.matches()) {
            if (!"POST".equals(method)) throw AppException.badRequest("Method not allowed. Use POST.");
            User user = authHandler.requireAuth(exchange, false);
            authService.requireRole(user, "ADMIN", "OFFICER");
            long id = Long.parseLong(approveMatcher.group(1));
            Map<String, Object> body = HttpUtil.readJsonBody(exchange);
            IotCapture approved = captureService.approveCapture(
                    user,
                    id,
                    JsonUtil.getString(body, "plateNumber"),
                    JsonUtil.getLong(body, "violationTypeId"),
                    JsonUtil.getString(body, "location"),
                    JsonUtil.getString(body, "reviewNote")
            );
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "capture", approved.toMap(),
                    "message", "Capture approved. Challan " + approved.toMap().get("challanNumber") + " created."
            ));
            return;
        }

        Matcher rejectMatcher = CAPTURE_REJECT.matcher(path);
        if (rejectMatcher.matches()) {
            if (!"POST".equals(method)) throw AppException.badRequest("Method not allowed. Use POST.");
            User user = authHandler.requireAuth(exchange, false);
            authService.requireRole(user, "ADMIN", "OFFICER");
            long id = Long.parseLong(rejectMatcher.group(1));
            Map<String, Object> body = HttpUtil.readJsonBody(exchange);
            IotCapture rejected = captureService.rejectCapture(user, id, JsonUtil.getString(body, "reviewNote"));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj(
                    "capture", rejected.toMap(),
                    "message", "Capture rejected. No fine was created."
            ));
            return;
        }

        Matcher idMatcher = CAPTURE_ID.matcher(path);
        if (idMatcher.matches()) {
            if (!"GET".equals(method)) throw AppException.badRequest("Method not allowed. Use GET.");
            User user = authHandler.requireAuth(exchange, false);
            authService.requireRole(user, "ADMIN", "OFFICER");
            long id = Long.parseLong(idMatcher.group(1));
            HttpUtil.sendJson(exchange, 200, JsonUtil.obj("capture", captureService.getCaptureById(id).toMap()));
            return;
        }

        throw AppException.notFound("API endpoint not found: " + path);
    }

    private void handleDeviceUpload(HttpExchange exchange) throws IOException {
        String apiKey = exchange.getRequestHeaders().getFirst("X-Device-Key");
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        String ctLower = contentType == null ? "" : contentType.toLowerCase();

        byte[] imageBytes;
        String declaredMime;
        String violationCode;
        String capturedAt;

        if (ctLower.contains("application/json")) {
            Map<String, Object> body = HttpUtil.readJsonBody(exchange);
            imageBytes = decodeBase64Image(JsonUtil.getString(body, "imageBase64"));
            declaredMime = JsonUtil.getString(body, "contentType");
            violationCode = JsonUtil.getString(body, "violationCode");
            capturedAt = JsonUtil.getString(body, "capturedAt");
        } else {
            // Raw binary upload (ideal for ESP32-CAM esp_camera_fb_get())
            imageBytes = HttpUtil.readBodyBytes(exchange, EvidenceStorageUtil.MAX_IMAGE_BYTES);
            declaredMime = contentType;
            violationCode = exchange.getRequestHeaders().getFirst("X-Violation-Code");
            capturedAt = exchange.getRequestHeaders().getFirst("X-Captured-At");
        }

        IotCapture created = captureService.ingestFromDevice(apiKey, violationCode, capturedAt, imageBytes, declaredMime);
        HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                "capture", created.toMap(),
                "message", "Capture uploaded and queued for officer review."
        ));
    }

    private void handleSimulatorUpload(HttpExchange exchange) throws IOException {
        Map<String, Object> body = HttpUtil.readJsonBody(exchange);
        Long deviceId = JsonUtil.getLong(body, "deviceId");
        String violationCode = JsonUtil.getString(body, "violationCode");
        String capturedAt = JsonUtil.getString(body, "capturedAt");
        String declaredMime = JsonUtil.getString(body, "contentType");
        byte[] imageBytes = decodeBase64Image(JsonUtil.getString(body, "imageBase64"));

        IotCapture created = captureService.ingestFromSimulator(deviceId, violationCode, capturedAt, imageBytes, declaredMime);
        HttpUtil.sendJson(exchange, 201, JsonUtil.obj(
                "capture", created.toMap(),
                "message", "Simulated capture uploaded and queued for officer review."
        ));
    }

    private byte[] decodeBase64Image(String raw) {
        if (raw == null || raw.isBlank()) {
            throw AppException.badRequest("Image data (imageBase64) is required.");
        }
        String payload = raw.trim();
        int commaIdx = payload.indexOf(',');
        if (payload.startsWith("data:") && commaIdx > 0) {
            payload = payload.substring(commaIdx + 1);
        }
        try {
            return Base64.getDecoder().decode(payload);
        } catch (IllegalArgumentException e) {
            throw AppException.badRequest("Invalid base64 image encoding.");
        }
    }

    private Long parseOptionalLong(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return Long.parseLong(raw.trim()); }
        catch (NumberFormatException e) { throw AppException.badRequest("Invalid deviceId parameter."); }
    }

    private int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try { return Integer.parseInt(raw.trim()); }
        catch (NumberFormatException e) { throw AppException.badRequest("Pagination parameters must be integers."); }
    }
}
