package services;

import dao.IotCaptureDao;
import dao.IotDeviceDao;
import dao.ViolationTypeDao;
import model.IotCapture;
import model.IotDevice;
import model.PagedResult;
import model.User;
import model.ViolationType;
import util.AppException;
import util.EvidenceStorageUtil;
import util.RateLimiter;
import util.Validator;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Business logic for IoT camera capture ingestion, simulator uploads, and protected evidence access.
 */
public class IotCaptureService {
    private static final DateTimeFormatter SPACE_DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter SPACE_DT_SEC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final IotCaptureDao captureDao;
    private final IotDeviceDao deviceDao;
    private final ViolationTypeDao violationTypeDao;
    private final IotDeviceService deviceService;
    private final TesseractOcrService ocrService;
    private final RateLimiter rateLimiter;

    public record EvidenceBinary(byte[] bytes, String mimeType) {
    }

    public IotCaptureService(IotCaptureDao captureDao, IotDeviceDao deviceDao,
                             ViolationTypeDao violationTypeDao, IotDeviceService deviceService,
                             TesseractOcrService ocrService) {
        this.captureDao = captureDao;
        this.deviceDao = deviceDao;
        this.violationTypeDao = violationTypeDao;
        this.deviceService = deviceService;
        this.ocrService = ocrService;
        // Max 10 captures per 60 seconds per device
        this.rateLimiter = new RateLimiter(10, 60);
    }

    public IotCapture ingestFromDevice(String plainApiKey, String violationCodeRaw,
                                       String capturedAtRaw, byte[] imageBytes, String declaredMime) {
        IotDevice device = deviceService.authenticateByApiKey(plainApiKey);
        if (!rateLimiter.tryAcquire(device.getId())) {
            throw new AppException(429, "Rate limit exceeded for this device. Maximum 10 uploads per minute.");
        }
        return storeCapture(device, violationCodeRaw, capturedAtRaw, imageBytes, declaredMime);
    }

    public IotCapture ingestFromSimulator(Long deviceId, String violationCodeRaw,
                                          String capturedAtRaw, byte[] imageBytes, String declaredMime) {
        if (deviceId == null || deviceId <= 0) {
            throw AppException.badRequest("Please select a registered device.");
        }
        try {
            IotDevice device = deviceDao.findById(deviceId);
            if (device == null) throw AppException.notFound("Selected device not found.");
            if (!device.isActive()) throw AppException.forbidden("Selected device is inactive.");
            deviceDao.touchLastSeen(device.getId());
            return storeCapture(device, violationCodeRaw, capturedAtRaw, imageBytes, declaredMime);
        } catch (SQLException e) {
            throw AppException.internal("Unable to look up selected device.", e);
        }
    }

    private IotCapture storeCapture(IotDevice device, String violationCodeRaw, String capturedAtRaw,
                                    byte[] imageBytes, String declaredMime) {
        String violationCode = (violationCodeRaw == null || violationCodeRaw.isBlank())
                ? device.getDefaultViolationCode()
                : violationCodeRaw.trim().toUpperCase().replace('-', '_').replace(' ', '_');

        LocalDateTime capturedAt = parseCapturedAt(capturedAtRaw);
        if (capturedAt.isAfter(LocalDateTime.now().plusMinutes(2))) {
            throw AppException.badRequest("Capture timestamp cannot be in the future.");
        }

        EvidenceStorageUtil.StoredImage stored = EvidenceStorageUtil.validateAndStore(imageBytes, declaredMime);
        try {
            if (captureDao.existsDuplicateBySha256(device.getId(), stored.sha256Hex())) {
                EvidenceStorageUtil.deleteQuietly(stored.relativeFileName());
                throw AppException.conflict("Duplicate capture detected (identical photo already uploaded by this device).");
            }

            Long violationTypeId = resolveViolationTypeId(violationCode, device.getDefaultViolationTypeId());

            // Run local Tesseract OCR (non-fatal: falls back to FAILED/UNAVAILABLE for manual officer review)
            TesseractOcrService.OcrResult ocr = ocrService.extractPlate(
                    EvidenceStorageUtil.resolveSafePath(stored.relativeFileName())
            );

            return captureDao.create(
                    device.getId(),
                    violationCode,
                    violationTypeId,
                    stored.relativeFileName(),
                    stored.mimeType(),
                    stored.sha256Hex(),
                    stored.sizeBytes(),
                    capturedAt.withSecond(0).withNano(0),
                    ocr.rawText(),
                    ocr.extractedPlate(),
                    ocr.status()
            );
        } catch (AppException e) {
            throw e;
        } catch (SQLException e) {
            EvidenceStorageUtil.deleteQuietly(stored.relativeFileName());
            throw AppException.internal("Unable to save capture record.", e);
        }
    }

    public PagedResult<IotCapture> listCaptures(String status, Long deviceId, String search, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, pageSize));
        try {
            return captureDao.list(status, deviceId, search, safePage, safeSize);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load captures.", e);
        }
    }

    public IotCapture getCaptureById(long id) {
        try {
            IotCapture c = captureDao.findById(id);
            if (c == null) throw AppException.notFound("Capture not found.");
            return c;
        } catch (SQLException e) {
            throw AppException.internal("Unable to load capture details.", e);
        }
    }

    public IotCapture rerunOcr(long captureId) {
        try {
            IotCapture capture = captureDao.findById(captureId);
            if (capture == null) throw AppException.notFound("Capture not found.");
            TesseractOcrService.OcrResult ocr = ocrService.extractPlate(
                    EvidenceStorageUtil.resolveSafePath(capture.getImagePath())
            );
            captureDao.updateOcrResult(captureId, ocr.rawText(), ocr.extractedPlate(), ocr.status());
            return captureDao.findById(captureId);
        } catch (SQLException e) {
            throw AppException.internal("Unable to re-run OCR.", e);
        }
    }

    public IotCapture approveCapture(User reviewer, long captureId, String plateRaw,
                                     Long violationTypeId, String locationRaw, String reviewNoteRaw) {
        String plate = Validator.validateVehicleNumber(plateRaw);
        if (violationTypeId == null || violationTypeId <= 0) {
            throw AppException.badRequest("Please select a valid violation type.");
        }
        String note = reviewNoteRaw == null ? null : reviewNoteRaw.trim();
        if (note != null && note.length() > 255) {
            throw AppException.badRequest("Review note must not exceed 255 characters.");
        }
        String locationOverride = locationRaw == null ? null : locationRaw.trim();
        if (locationOverride != null && locationOverride.length() > 200) {
            throw AppException.badRequest("Location must not exceed 200 characters.");
        }

        try {
            IotCaptureDao.ApproveResult result = captureDao.approveAndCreateFine(
                    captureId, reviewer.getId(), plate, violationTypeId, locationOverride, note
            );
            return switch (result.outcome()) {
                case APPROVED -> result.capture();
                case CAPTURE_NOT_FOUND -> throw AppException.notFound("Capture not found.");
                case ALREADY_REVIEWED -> throw AppException.conflict("This capture has already been " + result.currentStatus() + ".");
                case VEHICLE_NOT_FOUND -> throw AppException.notFound(
                        "No vehicle registered with plate " + plate + ". Register the vehicle first before approving."
                );
                case VIOLATION_INVALID -> throw AppException.badRequest("Selected violation type is invalid or inactive.");
            };
        } catch (SQLException e) {
            throw AppException.internal("Unable to approve capture and create fine.", e);
        }
    }

    public IotCapture rejectCapture(User reviewer, long captureId, String noteRaw) {
        String note = Validator.requireNonBlank(noteRaw, "Rejection reason", 255);
        try {
            IotCapture existing = captureDao.findById(captureId);
            if (existing == null) throw AppException.notFound("Capture not found.");
            if (!"PENDING".equals(existing.getStatus())) {
                throw AppException.conflict("Only PENDING captures can be rejected.");
            }
            boolean updated = captureDao.rejectCapture(captureId, reviewer.getId(), note);
            if (!updated) throw AppException.conflict("Capture status changed concurrently.");
            return captureDao.findById(captureId);
        } catch (SQLException e) {
            throw AppException.internal("Unable to reject capture.", e);
        }
    }

    public EvidenceBinary getEvidenceImage(User user, long captureId) {
        try {
            IotCapture capture = captureDao.findById(captureId);
            if (capture == null) {
                throw AppException.notFound("Capture not found.");
            }
            if ("OWNER".equals(user.getRole())) {
                if (!captureDao.isLinkedOwnerOfCapture(captureId, user.getId())) {
                    throw AppException.forbidden("You do not have permission to view this evidence photo.");
                }
            }
            byte[] bytes = EvidenceStorageUtil.readImageBytes(capture.getImagePath());
            return new EvidenceBinary(bytes, capture.getImageMime());
        } catch (SQLException e) {
            throw AppException.internal("Unable to authorize evidence photo access.", e);
        }
    }

    private Long resolveViolationTypeId(String code, long fallbackId) throws SQLException {
        List<ViolationType> all = violationTypeDao.list(code, null, 1, 50).items();
        for (ViolationType vt : all) {
            if (vt.getCode().equalsIgnoreCase(code)) {
                return vt.getId();
            }
        }
        return fallbackId;
    }

    private LocalDateTime parseCapturedAt(String raw) {
        if (raw == null || raw.isBlank()) {
            return LocalDateTime.now();
        }
        String s = raw.trim();
        try {
            if (s.endsWith("Z")) {
                s = s.substring(0, s.length() - 1);
            }
            if (s.contains("T")) {
                return LocalDateTime.parse(s);
            }
            if (s.length() == 16) {
                return LocalDateTime.parse(s, SPACE_DT);
            }
            return LocalDateTime.parse(s, SPACE_DT_SEC);
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Invalid capturedAt timestamp format. Use ISO-8601 (e.g. YYYY-MM-DDTHH:MM).");
        }
    }
}
