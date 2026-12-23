package services;

import dao.UserDao;
import model.User;
import util.AppException;
import util.PasswordUtil;
import util.SessionManager;
import util.Validator;

import java.sql.SQLException;
import java.util.Set;

/**
 * Authentication, session verification, role guard, and password management business logic.
 */
public class AuthService {
    private final UserDao userDao;
    private final SessionManager sessionManager;

    public record AuthResult(User user, SessionManager.Session session) {
    }

    public AuthService(UserDao userDao, SessionManager sessionManager) {
        this.userDao = userDao;
        this.sessionManager = sessionManager;
    }

    public AuthResult registerOwner(String fullNameRaw, String emailRaw, String phoneRaw,
                                    String password, String confirmPassword) {
        String fullName = Validator.requireNonBlank(fullNameRaw, "Full name", 120);
        String email = Validator.validateEmail(emailRaw);
        String phone = Validator.validatePhone(phoneRaw);
        Validator.validatePasswordStrength(password, "Password");
        if (confirmPassword != null && !password.equals(confirmPassword)) {
            throw AppException.badRequest("Password and confirm password do not match.");
        }

        try {
            if (userDao.existsByEmail(email)) {
                throw AppException.conflict("An account with this email address already exists.");
            }
            PasswordUtil.PasswordHash hash = PasswordUtil.hashPassword(password);
            User created = userDao.createUser(fullName, email, phone, hash.hash(), hash.salt(), "OWNER", null, false);
            SessionManager.Session session = sessionManager.createSession(created.getId());
            return new AuthResult(created, session);
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("An account with this email address already exists.");
            }
            throw AppException.internal("Unable to register account.", e);
        }
    }

    public AuthResult login(String emailRaw, String password) {
        String email = Validator.validateEmail(emailRaw);
        if (password == null || password.isEmpty()) {
            throw AppException.badRequest("Password is required.");
        }
        try {
            UserDao.UserAuthRecord record = userDao.findAuthByEmail(email);
            if (record == null || !PasswordUtil.verifyPassword(password, record.passwordHash(), record.salt())) {
                throw AppException.unauthorized("Invalid email or password.");
            }
            if (!record.user().isActive()) {
                throw AppException.forbidden("Your account has been deactivated. Contact an administrator.");
            }
            SessionManager.Session session = sessionManager.createSession(record.user().getId());
            return new AuthResult(record.user(), session);
        } catch (SQLException e) {
            throw AppException.internal("Unable to process login request.", e);
        }
    }

    public void logout(String token) {
        sessionManager.revokeSession(token);
    }

    /**
     * Resolves an active authenticated user from a session token.
     * Re-reads the DB row so deactivation, role, and password-change flags apply immediately.
     */
    public User authenticate(String token, boolean allowWhenMustChangePassword) {
        SessionManager.Session session = sessionManager.getValidSession(token);
        if (session == null) {
            throw AppException.unauthorized("Please sign in to continue.");
        }
        try {
            User user = userDao.findById(session.userId());
            if (user == null) {
                sessionManager.revokeSession(token);
                throw AppException.unauthorized("Session is no longer valid. Please sign in again.");
            }
            if (!user.isActive()) {
                sessionManager.revokeAllForUser(user.getId());
                throw AppException.forbidden("Your account has been deactivated. Contact an administrator.");
            }
            if (!allowWhenMustChangePassword && user.isMustChangePassword()) {
                throw AppException.forbidden("Password change required before accessing this resource.");
            }
            return user;
        } catch (SQLException e) {
            throw AppException.internal("Unable to verify session.", e);
        }
    }

    public void requireRole(User user, String... allowedRoles) {
        Set<String> allowed = Set.of(allowedRoles);
        if (!allowed.contains(user.getRole())) {
            throw AppException.forbidden("You do not have permission to perform this action.");
        }
    }

    public User changePassword(long userId, String currentPassword, String newPassword, String confirmPassword) {
        if (currentPassword == null || currentPassword.isEmpty()) {
            throw AppException.badRequest("Current password is required.");
        }
        Validator.validatePasswordStrength(newPassword, "New password");
        if (confirmPassword == null || !newPassword.equals(confirmPassword)) {
            throw AppException.badRequest("New password and confirm password do not match.");
        }
        if (currentPassword.equals(newPassword)) {
            throw AppException.badRequest("New password must be different from your current password.");
        }

        try {
            UserDao.UserAuthRecord record = userDao.findAuthById(userId);
            if (record == null) {
                throw AppException.notFound("User account not found.");
            }
            if (!PasswordUtil.verifyPassword(currentPassword, record.passwordHash(), record.salt())) {
                throw AppException.unauthorized("Current password is incorrect.");
            }
            PasswordUtil.PasswordHash newHash = PasswordUtil.hashPassword(newPassword);
            userDao.updatePassword(userId, newHash.hash(), newHash.salt(), false);
            return userDao.findById(userId);
        } catch (SQLException e) {
            throw AppException.internal("Unable to update password.", e);
        }
    }
}
