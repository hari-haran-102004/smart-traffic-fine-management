package model;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Domain model representing a registered IoT camera device.
 * The SHA-256 API key hash is intentionally never included in toPublicMap().
 */
public class IotDevice {
    private final long id;
    private final String name;
    private final String location;
    private final long defaultViolationTypeId;
    private final String defaultViolationCode;
    private final String defaultViolationName;
    private final String apiKeyPrefix;
    private final boolean active;
    private final LocalDateTime lastSeenAt;
    private final LocalDateTime createdAt;

    public IotDevice(long id, String name, String location, long defaultViolationTypeId,
                     String defaultViolationCode, String defaultViolationName,
                     String apiKeyPrefix, boolean active, LocalDateTime lastSeenAt, LocalDateTime createdAt) {
        this.id = id;
        this.name = name;
        this.location = location;
        this.defaultViolationTypeId = defaultViolationTypeId;
        this.defaultViolationCode = defaultViolationCode;
        this.defaultViolationName = defaultViolationName;
        this.apiKeyPrefix = apiKeyPrefix;
        this.active = active;
        this.lastSeenAt = lastSeenAt;
        this.createdAt = createdAt;
    }

    public long getId() { return id; }
    public String getName() { return name; }
    public String getLocation() { return location; }
    public long getDefaultViolationTypeId() { return defaultViolationTypeId; }
    public String getDefaultViolationCode() { return defaultViolationCode; }
    public String getDefaultViolationName() { return defaultViolationName; }
    public String getApiKeyPrefix() { return apiKeyPrefix; }
    public boolean isActive() { return active; }
    public LocalDateTime getLastSeenAt() { return lastSeenAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    public Map<String, Object> toPublicMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("name", name);
        map.put("location", location);
        map.put("defaultViolationTypeId", defaultViolationTypeId);
        map.put("defaultViolationCode", defaultViolationCode);
        map.put("defaultViolationName", defaultViolationName);
        map.put("apiKeyPrefix", apiKeyPrefix);
        map.put("active", active);
        map.put("lastSeenAt", lastSeenAt);
        map.put("createdAt", createdAt);
        return map;
    }
}
