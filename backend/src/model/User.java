package model;

import util.JsonUtil;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Domain model representing a row in the users table.
 * Password hash and salt are intentionally kept separate from public JSON serialization.
 */
public class User {
    private final long id;
    private final String fullName;
    private final String email;
    private final String phone;
    private final String role;
    private final String badgeNumber;
    private final boolean active;
    private final boolean mustChangePassword;
    private final LocalDateTime createdAt;

    public User(long id, String fullName, String email, String phone, String role,
                String badgeNumber, boolean active, boolean mustChangePassword, LocalDateTime createdAt) {
        this.id = id;
        this.fullName = fullName;
        this.email = email;
        this.phone = phone;
        this.role = role;
        this.badgeNumber = badgeNumber;
        this.active = active;
        this.mustChangePassword = mustChangePassword;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getRole() {
        return role;
    }

    public String getBadgeNumber() {
        return badgeNumber;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public Map<String, Object> toPublicMap() {
        return JsonUtil.obj(
                "id", id,
                "fullName", fullName,
                "email", email,
                "phone", phone,
                "role", role,
                "badgeNumber", badgeNumber,
                "active", active,
                "mustChangePassword", mustChangePassword,
                "createdAt", createdAt
        );
    }
}
