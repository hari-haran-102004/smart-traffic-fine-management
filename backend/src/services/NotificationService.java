package services;

import dao.NotificationDao;
import util.AppException;
import util.JsonUtil;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * Business logic for in-app notifications.
 */
public class NotificationService {
    private final NotificationDao notificationDao;

    public NotificationService(NotificationDao notificationDao) {
        this.notificationDao = notificationDao;
    }

    public Map<String, Object> listForUser(long userId, int limit) {
        int safeLimit = Math.min(50, Math.max(1, limit));
        try {
            List<Map<String, Object>> items = notificationDao.listForUser(userId, safeLimit);
            long unreadCount = notificationDao.countUnreadForUser(userId);
            return JsonUtil.obj(
                    "items", items,
                    "unreadCount", unreadCount
            );
        } catch (SQLException e) {
            throw AppException.internal("Unable to load notifications.", e);
        }
    }

    public void markRead(long notificationId, long userId) {
        try {
            boolean updated = notificationDao.markRead(notificationId, userId);
            if (!updated) {
                throw AppException.notFound("Notification not found.");
            }
        } catch (SQLException e) {
            throw AppException.internal("Unable to mark notification as read.", e);
        }
    }

    public int markAllRead(long userId) {
        try {
            return notificationDao.markAllRead(userId);
        } catch (SQLException e) {
            throw AppException.internal("Unable to mark notifications as read.", e);
        }
    }
}
