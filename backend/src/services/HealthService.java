package services;

import dao.DatabaseInitializer;
import util.AppException;
import util.JsonUtil;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Health check service delegating database checks to the DAO layer.
 */
public class HealthService {
    private final DatabaseInitializer dbInitializer;

    public HealthService(DatabaseInitializer dbInitializer) {
        this.dbInitializer = dbInitializer;
    }

    public Map<String, Object> getHealthStatus() {
        try {
            Map<String, Object> counts = dbInitializer.checkHealth();
            return JsonUtil.obj(
                    "status", "UP",
                    "database", "CONNECTED",
                    "serverTime", LocalDateTime.now(),
                    "counts", counts
            );
        } catch (SQLException e) {
            throw AppException.internal("Database health check failed.", e);
        }
    }
}
