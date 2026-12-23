package model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Domain model representing an uploaded IoT camera violation capture (pre- or post-review).
 */
public class IotCapture {
    private final long id;
    private final long deviceId;
    private final String deviceName;
    private final String deviceLocation;
    private final String violationCode;
    private final Long violationTypeId;
    private final String violationName;
    private final BigDecimal currentFineAmount;
    private final String imagePath;
    private final String imageMime;
    private final String imageSha256;
    private final long imageSizeBytes;
    private final LocalDateTime capturedAt;
    private final String ocrRawText;
    private final String ocrPlate;
    private final String ocrStatus;
    private final String reviewedPlate;
    private final String status;
    private final Long reviewedBy;
    private final String reviewerName;
    private final LocalDateTime reviewedAt;
    private final String reviewNote;
    private final Long fineId;
    private final String challanNumber;
    private final LocalDateTime createdAt;

    public IotCapture(long id, long deviceId, String deviceName, String deviceLocation,
                      String violationCode, Long violationTypeId, String violationName,
                      BigDecimal currentFineAmount, String imagePath, String imageMime,
                      String imageSha256, long imageSizeBytes, LocalDateTime capturedAt,
                      String ocrRawText, String ocrPlate, String ocrStatus,
                      String reviewedPlate, String status, Long reviewedBy,
                      String reviewerName, LocalDateTime reviewedAt, String reviewNote,
                      Long fineId, String challanNumber, LocalDateTime createdAt) {
        this.id = id;
        this.deviceId = deviceId;
        this.deviceName = deviceName;
        this.deviceLocation = deviceLocation;
        this.violationCode = violationCode;
        this.violationTypeId = violationTypeId;
        this.violationName = violationName;
        this.currentFineAmount = currentFineAmount;
        this.imagePath = imagePath;
        this.imageMime = imageMime;
        this.imageSha256 = imageSha256;
        this.imageSizeBytes = imageSizeBytes;
        this.capturedAt = capturedAt;
        this.ocrRawText = ocrRawText;
        this.ocrPlate = ocrPlate;
        this.ocrStatus = ocrStatus;
        this.reviewedPlate = reviewedPlate;
        this.status = status;
        this.reviewedBy = reviewedBy;
        this.reviewerName = reviewerName;
        this.reviewedAt = reviewedAt;
        this.reviewNote = reviewNote;
        this.fineId = fineId;
        this.challanNumber = challanNumber;
        this.createdAt = createdAt;
    }

    public long getId() { return id; }
    public long getDeviceId() { return deviceId; }
    public String getDeviceLocation() { return deviceLocation; }
    public String getViolationCode() { return violationCode; }
    public Long getViolationTypeId() { return violationTypeId; }
    public String getImagePath() { return imagePath; }
    public String getImageMime() { return imageMime; }
    public LocalDateTime getCapturedAt() { return capturedAt; }
    public String getOcrPlate() { return ocrPlate; }
    public String getStatus() { return status; }
    public Long getFineId() { return fineId; }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("deviceId", deviceId);
        map.put("deviceName", deviceName);
        map.put("deviceLocation", deviceLocation);
        map.put("violationCode", violationCode);
        map.put("violationTypeId", violationTypeId);
        map.put("violationName", violationName);
        map.put("currentFineAmount", currentFineAmount);
        map.put("imageMime", imageMime);
        map.put("imageSizeBytes", imageSizeBytes);
        map.put("imageUrl", "/api/iot/captures/" + id + "/image");
        map.put("capturedAt", capturedAt);
        map.put("ocrRawText", ocrRawText);
        map.put("ocrPlate", ocrPlate);
        map.put("ocrStatus", ocrStatus);
        map.put("reviewedPlate", reviewedPlate);
        map.put("status", status);
        map.put("reviewedBy", reviewedBy);
        map.put("reviewerName", reviewerName);
        map.put("reviewedAt", reviewedAt);
        map.put("reviewNote", reviewNote);
        map.put("fineId", fineId);
        map.put("challanNumber", challanNumber);
        map.put("createdAt", createdAt);
        return map;
    }
}
