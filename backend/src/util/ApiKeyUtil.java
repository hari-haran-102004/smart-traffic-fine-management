package util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Generates and hashes IoT device API keys (SHA-256 hex stored in DB; plaintext shown once).
 */
public final class ApiKeyUtil {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();

    public record GeneratedKey(String plainKey, String sha256Hash, String prefix) {
    }

    private ApiKeyUtil() {
    }

    public static GeneratedKey generateDeviceKey() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String plain = "tfd_" + body;
        String hash = sha256Hex(plain.getBytes(StandardCharsets.UTF_8));
        String prefix = plain.substring(0, 10) + "..." + plain.substring(plain.length() - 4);
        return new GeneratedKey(plain, hash, prefix);
    }

    public static String sha256Hex(String value) {
        if (value == null) return "";
        return sha256Hex(value.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HEX.formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable.", e);
        }
    }

    public static boolean constantTimeEquals(String hexA, String hexB) {
        if (hexA == null || hexB == null) return false;
        return MessageDigest.isEqual(
                hexA.getBytes(StandardCharsets.UTF_8),
                hexB.getBytes(StandardCharsets.UTF_8)
        );
    }
}
