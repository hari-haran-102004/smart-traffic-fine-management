package model;

import util.JsonUtil;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Domain model representing a row in the violation_types table.
 */
public class ViolationType {
    private final long id;
    private final String code;
    private final String name;
    private final String description;
    private final BigDecimal fineAmount;
    private final boolean active;

    public ViolationType(long id, String code, String name, String description, BigDecimal fineAmount, boolean active) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.description = description;
        this.fineAmount = fineAmount;
        this.active = active;
    }

    public long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getFineAmount() {
        return fineAmount;
    }

    public boolean isActive() {
        return active;
    }

    public Map<String, Object> toMap() {
        return JsonUtil.obj(
                "id", id,
                "code", code,
                "name", name,
                "description", description,
                "fineAmount", fineAmount,
                "active", active
        );
    }
}
