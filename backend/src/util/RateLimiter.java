package util;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple thread-safe sliding-window rate limiter (e.g., max 10 captures/min per device).
 */
public class RateLimiter {
    private final int maxRequests;
    private final long windowMillis;
    private final Map<Long, Deque<Long>> buckets = new ConcurrentHashMap<>();

    public RateLimiter(int maxRequests, long windowSeconds) {
        this.maxRequests = maxRequests;
        this.windowMillis = windowSeconds * 1000L;
    }

    public boolean tryAcquire(long deviceId) {
        long now = Instant.now().toEpochMilli();
        Deque<Long> deque = buckets.computeIfAbsent(deviceId, k -> new ArrayDeque<>());
        synchronized (deque) {
            long cutoff = now - windowMillis;
            while (!deque.isEmpty() && deque.peekFirst() < cutoff) {
                deque.pollFirst();
            }
            if (deque.size() >= maxRequests) {
                return false;
            }
            deque.addLast(now);
            return true;
        }
    }
}
