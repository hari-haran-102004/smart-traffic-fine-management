package model;

import util.JsonUtil;

import java.util.List;
import java.util.Map;

/**
 * Generic paginated response container.
 */
public record PagedResult<T>(List<T> items, int page, int pageSize, long totalItems) {
    public int totalPages() {
        if (pageSize <= 0) return 0;
        return (int) Math.max(1, (totalItems + pageSize - 1) / pageSize);
    }

    public Map<String, Object> toMap(List<?> serializedItems) {
        return JsonUtil.obj(
                "items", serializedItems,
                "page", page,
                "pageSize", pageSize,
                "totalItems", totalItems,
                "totalPages", totalPages()
        );
    }
}
