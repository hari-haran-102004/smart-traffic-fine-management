package services;

import dao.ViolationTypeDao;
import model.PagedResult;
import model.ViolationType;
import util.AppException;
import util.Validator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.regex.Pattern;

/**
 * Business logic for managing violation types and standard fine amounts.
 */
public class ViolationTypeService {
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z0-9_]{2,40}$");
    private static final BigDecimal MAX_FINE_AMOUNT = new BigDecimal("1000000.00");

    private final ViolationTypeDao violationTypeDao;

    public ViolationTypeService(ViolationTypeDao violationTypeDao) {
        this.violationTypeDao = violationTypeDao;
    }

    public PagedResult<ViolationType> list(String search, Boolean activeFilter, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, pageSize));
        try {
            return violationTypeDao.list(search, activeFilter, safePage, safeSize);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load violation types.", e);
        }
    }

    public ViolationType getById(long id, boolean allowInactive) {
        try {
            ViolationType vt = violationTypeDao.findById(id);
            if (vt == null || (!allowInactive && !vt.isActive())) {
                throw AppException.notFound("Violation type not found.");
            }
            return vt;
        } catch (SQLException e) {
            throw AppException.internal("Unable to load violation type.", e);
        }
    }

    public ViolationType create(String codeRaw, String nameRaw, String descriptionRaw, BigDecimal fineAmountRaw) {
        String code = normalizeAndValidateCode(codeRaw);
        String name = Validator.requireNonBlank(nameRaw, "Violation name", 120);
        String description = sanitizeDescription(descriptionRaw);
        BigDecimal fineAmount = validateAmount(fineAmountRaw);

        try {
            if (violationTypeDao.existsByCode(code, null)) {
                throw AppException.conflict("A violation type with code '" + code + "' already exists.");
            }
            return violationTypeDao.create(code, name, description, fineAmount);
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("A violation type with code '" + code + "' already exists.");
            }
            throw AppException.internal("Unable to create violation type.", e);
        }
    }

    public ViolationType update(long id, String codeRaw, String nameRaw, String descriptionRaw, BigDecimal fineAmountRaw) {
        String code = normalizeAndValidateCode(codeRaw);
        String name = Validator.requireNonBlank(nameRaw, "Violation name", 120);
        String description = sanitizeDescription(descriptionRaw);
        BigDecimal fineAmount = validateAmount(fineAmountRaw);

        try {
            if (violationTypeDao.findById(id) == null) {
                throw AppException.notFound("Violation type not found.");
            }
            if (violationTypeDao.existsByCode(code, id)) {
                throw AppException.conflict("Another violation type already uses code '" + code + "'.");
            }
            // Note: Existing fines retain their snapshotted amount in fines.amount.
            ViolationType updated = violationTypeDao.update(id, code, name, description, fineAmount);
            if (updated == null) {
                throw AppException.notFound("Violation type not found.");
            }
            return updated;
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("Another violation type already uses code '" + code + "'.");
            }
            throw AppException.internal("Unable to update violation type.", e);
        }
    }

    public ViolationType setActive(long id, boolean active) {
        try {
            ViolationType updated = violationTypeDao.updateActive(id, active);
            if (updated == null) {
                throw AppException.notFound("Violation type not found.");
            }
            return updated;
        } catch (SQLException e) {
            throw AppException.internal("Unable to update violation type status.", e);
        }
    }

    private String normalizeAndValidateCode(String raw) {
        String code = Validator.requireNonBlank(raw, "Violation code", 40)
                .toUpperCase()
                .replace('-', '_')
                .replace(' ', '_');
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw AppException.badRequest("Violation code must be 2–40 characters using letters, numbers, or underscores.");
        }
        return code;
    }

    private String sanitizeDescription(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 500) {
            throw AppException.badRequest("Description must not exceed 500 characters.");
        }
        return trimmed;
    }

    private BigDecimal validateAmount(BigDecimal raw) {
        if (raw == null) {
            throw AppException.badRequest("Fine amount is required.");
        }
        if (raw.compareTo(BigDecimal.ZERO) <= 0) {
            throw AppException.badRequest("Fine amount must be greater than zero.");
        }
        if (raw.compareTo(MAX_FINE_AMOUNT) > 0) {
            throw AppException.badRequest("Fine amount must not exceed 1,000,000.00.");
        }
        return raw.setScale(2, RoundingMode.HALF_UP);
    }
}
