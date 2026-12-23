package services;

import dao.FineDao;
import dao.VehicleDao;
import dao.ViolationTypeDao;
import model.Fine;
import model.PagedResult;
import model.User;
import model.Vehicle;
import model.ViolationType;
import util.AppException;
import util.Validator;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;

/**
 * Business logic for issuing, searching, viewing, summarizing, and cancelling traffic fines.
 */
public class FineService {
    private static final Set<String> VALID_STATUSES = Set.of("PENDING", "PAID", "CANCELLED");
    private static final DateTimeFormatter SPACE_DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter SPACE_DT_SEC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final FineDao fineDao;
    private final VehicleDao vehicleDao;
    private final ViolationTypeDao violationTypeDao;

    public FineService(FineDao fineDao, VehicleDao vehicleDao, ViolationTypeDao violationTypeDao) {
        this.fineDao = fineDao;
        this.vehicleDao = vehicleDao;
        this.violationTypeDao = violationTypeDao;
    }

    /**
     * Issues a new fine. The fine amount is strictly snapshotted from violation_types on the server.
     */
    public Fine issueFine(User officer, Long vehicleId, String vehicleNumberRaw, Long violationTypeId,
                          String locationRaw, String violationTimeRaw) {
        if (!"OFFICER".equals(officer.getRole())) {
            throw AppException.forbidden("Only traffic officers can issue fines.");
        }
        if (violationTypeId == null) {
            throw AppException.badRequest("Violation type is required.");
        }
        String location = Validator.requireNonBlank(locationRaw, "Location", 200);
        LocalDateTime violationTime = parseViolationTime(violationTimeRaw);
        if (violationTime.isAfter(LocalDateTime.now().plusMinutes(1))) {
            throw AppException.badRequest("Violation date and time cannot be in the future.");
        }

        // Normalize to minute precision for consistent duplicate detection with HTML datetime-local
        violationTime = violationTime.withSecond(0).withNano(0);

        try {
            Vehicle vehicle;
            if (vehicleId != null) {
                vehicle = vehicleDao.findById(vehicleId);
            } else if (vehicleNumberRaw != null && !vehicleNumberRaw.isBlank()) {
                String normalized = Validator.validateVehicleNumber(vehicleNumberRaw);
                vehicle = vehicleDao.findByVehicleNumber(normalized);
            } else {
                throw AppException.badRequest("Vehicle ID or vehicle number is required.");
            }
            if (vehicle == null) {
                throw AppException.notFound("Vehicle not found. Please register the vehicle first.");
            }

            ViolationType vt = violationTypeDao.findById(violationTypeId);
            if (vt == null || !vt.isActive()) {
                throw AppException.badRequest("Selected violation type is invalid or inactive.");
            }

            LocalDate dueDate = LocalDate.now().plusDays(30);
            Fine created = fineDao.createFine(
                    vehicle.getId(),
                    vt.getId(),
                    officer.getId(),
                    vt.getFineAmount(), // server-authoritative price snapshot
                    location,
                    violationTime,
                    dueDate
            );
            if (created == null) {
                throw AppException.conflict("A fine for this vehicle, violation type, and time already exists.");
            }
            return created;
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("Duplicate challan detected. Please try submitting again.");
            }
            throw AppException.internal("Unable to issue fine.", e);
        }
    }

    public PagedResult<Fine> listFines(User user, String search, String statusRaw, boolean overdueOnly,
                                       String fromRaw, String toRaw, Long violationTypeId,
                                       Long officerIdParam, int page, int pageSize) {
        String status = normalizeStatusFilter(statusRaw);
        LocalDate fromDate = parseOptionalDate(fromRaw, "from");
        LocalDate toDate = parseOptionalDate(toRaw, "to");
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw AppException.badRequest("'From' date cannot be after 'To' date.");
        }

        Long scopedOfficerId = null;
        Long scopedOwnerId = null;
        switch (user.getRole()) {
            case "ADMIN" -> scopedOfficerId = officerIdParam;
            case "OFFICER" -> scopedOfficerId = user.getId();
            case "OWNER" -> scopedOwnerId = user.getId();
            default -> throw AppException.forbidden("Access denied.");
        }

        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, pageSize));
        FineDao.FineFilter filter = new FineDao.FineFilter(
                search, status, overdueOnly, fromDate, toDate, violationTypeId, scopedOfficerId, scopedOwnerId, null
        );
        try {
            return fineDao.listFines(filter, safePage, safeSize);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load fines.", e);
        }
    }

    public Fine getFineById(User user, long id) {
        try {
            Fine fine = fineDao.findById(id);
            if (fine == null) {
                throw AppException.notFound("Fine not found.");
            }
            assertCanAccessFine(user, fine);
            return fine;
        } catch (SQLException e) {
            throw AppException.internal("Unable to load fine details.", e);
        }
    }

    public Fine cancelFine(User admin, long id, String reasonRaw) {
        if (!"ADMIN".equals(admin.getRole())) {
            throw AppException.forbidden("Only administrators can cancel fines.");
        }
        String reason = Validator.requireNonBlank(reasonRaw, "Cancellation reason", 255);
        try {
            Fine existing = fineDao.findById(id);
            if (existing == null) {
                throw AppException.notFound("Fine not found.");
            }
            if (!"PENDING".equals(existing.getStatus())) {
                throw AppException.conflict("Only PENDING fines can be cancelled. Current status: " + existing.getStatus() + ".");
            }
            boolean updated = fineDao.cancelPendingFine(id, reason);
            if (!updated) {
                throw AppException.conflict("Fine status changed concurrently and could not be cancelled.");
            }
            return fineDao.findById(id);
        } catch (SQLException e) {
            throw AppException.internal("Unable to cancel fine.", e);
        }
    }

    public Map<String, Object> getSummary(User user) {
        Long officerId = "OFFICER".equals(user.getRole()) ? user.getId() : null;
        Long ownerId = "OWNER".equals(user.getRole()) ? user.getId() : null;
        try {
            return fineDao.getSummary(officerId, ownerId);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load fine summary.", e);
        }
    }

    public void assertCanAccessFine(User user, Fine fine) {
        switch (user.getRole()) {
            case "ADMIN" -> { /* allowed */ }
            case "OFFICER" -> {
                if (fine.getOfficerId() != user.getId()) {
                    throw AppException.forbidden("You can only view fines issued by you.");
                }
            }
            case "OWNER" -> {
                if (fine.getOwnerUserId() == null || !fine.getOwnerUserId().equals(user.getId())) {
                    throw AppException.forbidden("You can only view fines for your linked vehicles.");
                }
            }
            default -> throw AppException.forbidden("Access denied.");
        }
    }

    private LocalDateTime parseViolationTime(String raw) {
        String s = Validator.requireNonBlank(raw, "Violation date and time", 40);
        try {
            if (s.contains("T")) {
                return LocalDateTime.parse(s);
            }
            if (s.length() == 16) {
                return LocalDateTime.parse(s, SPACE_DT);
            }
            return LocalDateTime.parse(s, SPACE_DT_SEC);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Invalid violation date/time format. Use YYYY-MM-DDTHH:MM.");
        }
    }

    private LocalDate parseOptionalDate(String raw, String label) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Invalid '" + label + "' date format. Use YYYY-MM-DD.");
        }
    }

    private String normalizeStatusFilter(String raw) {
        if (raw == null || raw.isBlank() || "ALL".equalsIgnoreCase(raw)) return null;
        String upper = raw.trim().toUpperCase();
        if (!VALID_STATUSES.contains(upper)) {
            throw AppException.badRequest("Invalid status filter. Use PENDING, PAID, or CANCELLED.");
        }
        return upper;
    }
}
