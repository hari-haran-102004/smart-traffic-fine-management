package util;

import java.util.regex.Pattern;

/**
 * Shared server-side input normalization and validation rules.
 */
public final class Validator {
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("^[0-9]{10}$");
    private static final Pattern VEHICLE_NUMBER_PATTERN =
            Pattern.compile("^[A-Z]{2}[0-9]{1,2}[A-Z]{1,3}[0-9]{4}$");

    private Validator() {
    }

    public static String requireNonBlank(String value, String fieldLabel, int maxLen) {
        if (value == null || value.trim().isEmpty()) {
            throw AppException.badRequest(fieldLabel + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw AppException.badRequest(fieldLabel + " must not exceed " + maxLen + " characters.");
        }
        return trimmed;
    }

    public static String validateEmail(String raw) {
        String email = requireNonBlank(raw, "Email", 160).toLowerCase();
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            throw AppException.badRequest("Please enter a valid email address.");
        }
        return email;
    }

    public static String normalizePhone(String raw) {
        if (raw == null) {
            return "";
        }
        String digits = raw.replaceAll("[\\s\\-()+]", "");
        // Strip leading India country code 91 if a 12-digit number is entered
        if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        }
        return digits;
    }

    public static String validatePhone(String raw) {
        String normalized = normalizePhone(raw);
        if (!PHONE_PATTERN.matcher(normalized).matches()) {
            throw AppException.badRequest("Phone number must be a valid 10-digit number.");
        }
        return normalized;
    }

    public static void validatePasswordStrength(String password, String fieldLabel) {
        if (password == null || password.isEmpty()) {
            throw AppException.badRequest(fieldLabel + " is required.");
        }
        if (password.length() < 8) {
            throw AppException.badRequest(fieldLabel + " must be at least 8 characters long.");
        }
        if (password.length() > 128) {
            throw AppException.badRequest(fieldLabel + " must not exceed 128 characters.");
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isLetter(c)) hasLetter = true;
            if (Character.isDigit(c)) hasDigit = true;
        }
        if (!hasLetter || !hasDigit) {
            throw AppException.badRequest(fieldLabel + " must contain at least one letter and one number.");
        }
    }

    public static String normalizeVehicleNumber(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[\\s\\-]+", "").toUpperCase();
    }

    public static String validateVehicleNumber(String raw) {
        String normalized = normalizeVehicleNumber(raw);
        if (!VEHICLE_NUMBER_PATTERN.matcher(normalized).matches()) {
            throw AppException.badRequest("Invalid vehicle number format. Example: TN49AB1234.");
        }
        return normalized;
    }
}
