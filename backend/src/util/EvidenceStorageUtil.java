package util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * Validates and stores uploaded evidence photos outside /frontend using UUID filenames.
 */
public final class EvidenceStorageUtil {
    public static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024; // 5 MB
    public static final Path STORAGE_ROOT = Paths.get("uploads", "evidence").toAbsolutePath().normalize();

    public record StoredImage(String relativeFileName, String mimeType, String sha256Hex, long sizeBytes) {
    }

    private EvidenceStorageUtil() {
    }

    public static String detectImageMime(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return null;
        }
        // JPEG magic bytes: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // PNG magic bytes: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            return "image/png";
        }
        return null;
    }

    public static StoredImage validateAndStore(byte[] bytes, String declaredMime) {
        if (bytes == null || bytes.length == 0) {
            throw AppException.badRequest("Evidence image is required.");
        }
        if (bytes.length > MAX_IMAGE_BYTES) {
            throw AppException.badRequest("Image size exceeds the 5 MB maximum limit.");
        }
        String detectedMime = detectImageMime(bytes);
        if (detectedMime == null) {
            throw AppException.badRequest("Invalid image file. Only valid JPEG and PNG photos are accepted.");
        }
        if (declaredMime != null && !declaredMime.isBlank()) {
            String normalized = declaredMime.toLowerCase().split(";", 2)[0].trim();
            if (!normalized.equals(detectedMime) && !(normalized.equals("image/jpg") && detectedMime.equals("image/jpeg"))) {
                // Allow octet-stream from raw embedded clients (ESP32-CAM)
                if (!normalized.equals("application/octet-stream")) {
                    throw AppException.badRequest("Declared image type does not match actual file content.");
                }
            }
        }

        String ext = "image/png".equals(detectedMime) ? ".png" : ".jpg";
        String fileName = UUID.randomUUID().toString() + ext;
        String sha256 = ApiKeyUtil.sha256Hex(bytes);

        try {
            Files.createDirectories(STORAGE_ROOT);
            Path target = STORAGE_ROOT.resolve(fileName).normalize();
            if (!target.startsWith(STORAGE_ROOT)) {
                throw AppException.forbidden("Invalid evidence storage path.");
            }
            Files.write(target, bytes);
            return new StoredImage(fileName, detectedMime, sha256, bytes.length);
        } catch (IOException e) {
            throw AppException.internal("Unable to store evidence image.", e);
        }
    }

    public static Path resolveSafePath(String storedFileName) {
        if (storedFileName == null || storedFileName.isBlank()
                || storedFileName.contains("..") || storedFileName.contains("/") || storedFileName.contains("\\")) {
            throw AppException.forbidden("Invalid evidence path.");
        }
        Path candidate = STORAGE_ROOT.resolve(storedFileName).normalize();
        if (!candidate.startsWith(STORAGE_ROOT)) {
            throw AppException.forbidden("Invalid evidence path.");
        }
        return candidate;
    }

    public static byte[] readImageBytes(String storedFileName) {
        if (storedFileName == null || storedFileName.isBlank()) {
            throw AppException.notFound("Evidence photo is no longer available on disk.");
        }
        Path path = resolveSafePath(storedFileName);
        if (!Files.isRegularFile(path)) {
            throw AppException.notFound("Evidence photo is no longer available on disk.");
        }
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw AppException.notFound("Evidence photo could not be read from disk.");
        }
    }

    public static void deleteQuietly(String storedFileName) {
        try {
            Files.deleteIfExists(resolveSafePath(storedFileName));
        } catch (Exception ignored) {
            // best-effort cleanup on duplicate/rollback
        }
    }
}
