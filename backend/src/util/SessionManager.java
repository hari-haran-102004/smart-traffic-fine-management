package util;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory session store using 256-bit SecureRandom tokens with expiry.
 */
public class SessionManager {
    public static final String COOKIE_NAME = "TF_SESSION";
    public static final Duration SESSION_TTL = Duration.ofHours(2);

    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Session(String token, long userId, Instant expiresAt) {
        public boolean isExpired(Instant now) {
            return !expiresAt.isAfter(now);
        }
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    public Session createSession(long userId) {
        cleanupExpired();
        byte[] raw = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Session session = new Session(token, userId, Instant.now().plus(SESSION_TTL));
        sessions.put(token, session);
        return session;
    }

    public Session getValidSession(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        Session session = sessions.get(token);
        if (session == null) {
            return null;
        }
        if (session.isExpired(Instant.now())) {
            sessions.remove(token);
            return null;
        }
        return session;
    }

    public void revokeSession(String token) {
        if (token != null && !token.isEmpty()) {
            sessions.remove(token);
        }
    }

    public void revokeAllForUser(long userId) {
        sessions.entrySet().removeIf(entry -> entry.getValue().userId() == userId);
    }

    private void cleanupExpired() {
        Instant now = Instant.now();
        sessions.entrySet().removeIf(entry -> entry.getValue().isExpired(now));
    }
}
