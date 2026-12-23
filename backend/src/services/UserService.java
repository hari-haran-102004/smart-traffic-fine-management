package services;

import dao.UserDao;
import model.PagedResult;
import model.User;
import util.AppException;
import util.PasswordUtil;
import util.SessionManager;
import util.Validator;

import java.sql.SQLException;

/**
 * Business logic for administrator management of traffic officer accounts.
 */
public class UserService {
    private final UserDao userDao;
    private final SessionManager sessionManager;

    public UserService(UserDao userDao, SessionManager sessionManager) {
        this.userDao = userDao;
        this.sessionManager = sessionManager;
    }

    public PagedResult<User> listOfficers(String search, Boolean active, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, pageSize));
        try {
            return userDao.listOfficers(search, active, safePage, safeSize);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load officers.", e);
        }
    }

    public User getOfficerById(long id) {
        try {
            User officer = userDao.findOfficerById(id);
            if (officer == null) {
                throw AppException.notFound("Officer not found.");
            }
            return officer;
        } catch (SQLException e) {
            throw AppException.internal("Unable to fetch officer details.", e);
        }
    }

    public User createOfficer(String fullNameRaw, String emailRaw, String phoneRaw,
                              String badgeNumberRaw, String tempPassword) {
        String fullName = Validator.requireNonBlank(fullNameRaw, "Full name", 120);
        String email = Validator.validateEmail(emailRaw);
        String phone = Validator.validatePhone(phoneRaw);
        String badgeNumber = Validator.requireNonBlank(badgeNumberRaw, "Badge number", 50).toUpperCase();
        Validator.validatePasswordStrength(tempPassword, "Temporary password");

        try {
            if (userDao.existsByEmail(email)) {
                throw AppException.conflict("An account with this email address already exists.");
            }
            if (userDao.existsByBadgeNumber(badgeNumber, null)) {
                throw AppException.conflict("An officer with this badge number already exists.");
            }
            PasswordUtil.PasswordHash hash = PasswordUtil.hashPassword(tempPassword);
            return userDao.createUser(fullName, email, phone, hash.hash(), hash.salt(), "OFFICER", badgeNumber, true);
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("An account with this email or badge number already exists.");
            }
            throw AppException.internal("Unable to create officer account.", e);
        }
    }

    public User updateOfficer(long id, String fullNameRaw, String emailRaw, String phoneRaw, String badgeNumberRaw) {
        String fullName = Validator.requireNonBlank(fullNameRaw, "Full name", 120);
        String email = Validator.validateEmail(emailRaw);
        String phone = Validator.validatePhone(phoneRaw);
        String badgeNumber = Validator.requireNonBlank(badgeNumberRaw, "Badge number", 50).toUpperCase();

        try {
            if (userDao.findOfficerById(id) == null) {
                throw AppException.notFound("Officer not found.");
            }
            if (userDao.existsByEmailExcludingId(email, id)) {
                throw AppException.conflict("Another account already uses this email address.");
            }
            if (userDao.existsByBadgeNumber(badgeNumber, id)) {
                throw AppException.conflict("Another officer already uses this badge number.");
            }
            User updated = userDao.updateOfficer(id, fullName, email, phone, badgeNumber);
            if (updated == null) {
                throw AppException.notFound("Officer not found.");
            }
            return updated;
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("Another account already uses this email address.");
            }
            throw AppException.internal("Unable to update officer details.", e);
        }
    }

    public User setOfficerActive(long id, boolean active) {
        try {
            User updated = userDao.updateOfficerActive(id, active);
            if (updated == null) {
                throw AppException.notFound("Officer not found.");
            }
            if (!active) {
                sessionManager.revokeAllForUser(id);
            }
            return updated;
        } catch (SQLException e) {
            throw AppException.internal("Unable to update officer status.", e);
        }
    }
}
