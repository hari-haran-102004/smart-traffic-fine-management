package model;

import util.JsonUtil;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Enriched domain model for a fine (challan) joined with vehicle, violation type, officer, and optional payment info.
 */
public class Fine {
    private final long id;
    private final String challanNumber;
    private final long vehicleId;
    private final String vehicleNumber;
    private final String ownerName;
    private final String ownerPhone;
    private final Long ownerUserId;
    private final String vehicleType;
    private final long violationTypeId;
    private final String violationCode;
    private final String violationName;
    private final long officerId;
    private final String officerName;
    private final String officerBadge;
    private final BigDecimal amount;
    private final String location;
    private final LocalDateTime violationTime;
    private final LocalDate dueDate;
    private final String status;
    private final String cancelReason;
    private final LocalDateTime createdAt;
    private final Long paymentId;
    private final String receiptNumber;
    private final Long captureId;

    public Fine(long id, String challanNumber, long vehicleId, String vehicleNumber,
                String ownerName, String ownerPhone, Long ownerUserId, String vehicleType,
                long violationTypeId, String violationCode, String violationName,
                long officerId, String officerName, String officerBadge,
                BigDecimal amount, String location, LocalDateTime violationTime,
                LocalDate dueDate, String status, String cancelReason, LocalDateTime createdAt,
                Long paymentId, String receiptNumber, Long captureId) {
        this.id = id;
        this.challanNumber = challanNumber;
        this.vehicleId = vehicleId;
        this.vehicleNumber = vehicleNumber;
        this.ownerName = ownerName;
        this.ownerPhone = ownerPhone;
        this.ownerUserId = ownerUserId;
        this.vehicleType = vehicleType;
        this.violationTypeId = violationTypeId;
        this.violationCode = violationCode;
        this.violationName = violationName;
        this.officerId = officerId;
        this.officerName = officerName;
        this.officerBadge = officerBadge;
        this.amount = amount;
        this.location = location;
        this.violationTime = violationTime;
        this.dueDate = dueDate;
        this.status = status;
        this.cancelReason = cancelReason;
        this.createdAt = createdAt;
        this.paymentId = paymentId;
        this.receiptNumber = receiptNumber;
        this.captureId = captureId;
    }

    public long getId() { return id; }
    public String getChallanNumber() { return challanNumber; }
    public long getVehicleId() { return vehicleId; }
    public String getVehicleNumber() { return vehicleNumber; }
    public Long getOwnerUserId() { return ownerUserId; }
    public long getOfficerId() { return officerId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getDueDate() { return dueDate; }
    public String getStatus() { return status; }
    public Long getPaymentId() { return paymentId; }
    public String getReceiptNumber() { return receiptNumber; }
    public Long getCaptureId() { return captureId; }

    public boolean isOverdue() {
        return "PENDING".equals(status) && dueDate != null && dueDate.isBefore(LocalDate.now());
    }

    public long getDaysOverdue() {
        if (!isOverdue()) return 0;
        return ChronoUnit.DAYS.between(dueDate, LocalDate.now());
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("challanNumber", challanNumber);
        map.put("vehicleId", vehicleId);
        map.put("vehicleNumber", vehicleNumber);
        map.put("ownerName", ownerName);
        map.put("ownerPhone", ownerPhone);
        map.put("ownerUserId", ownerUserId);
        map.put("vehicleType", vehicleType);
        map.put("violationTypeId", violationTypeId);
        map.put("violationCode", violationCode);
        map.put("violationName", violationName);
        map.put("officerId", officerId);
        map.put("officerName", officerName);
        map.put("officerBadge", officerBadge);
        map.put("amount", amount);
        map.put("location", location);
        map.put("violationTime", violationTime);
        map.put("dueDate", dueDate);
        map.put("status", status);
        map.put("isOverdue", isOverdue());
        map.put("daysOverdue", getDaysOverdue());
        map.put("cancelReason", cancelReason);
        map.put("createdAt", createdAt);
        map.put("paymentId", paymentId);
        map.put("receiptNumber", receiptNumber);
        map.put("captureId", captureId);
        map.put("evidenceUrl", captureId != null ? "/api/iot/captures/" + captureId + "/image" : null);
        return map;
    }

    public static Map<String, Object> summaryMap(long total, long pending, BigDecimal pendingAmt,
                                                 long overdue, BigDecimal overdueAmt,
                                                 long paid, BigDecimal paidAmt, long cancelled) {
        return JsonUtil.obj(
                "totalFines", total,
                "pendingCount", pending,
                "pendingAmount", pendingAmt,
                "overdueCount", overdue,
                "overdueAmount", overdueAmt,
                "paidCount", paid,
                "paidAmount", paidAmt,
                "cancelledCount", cancelled
        );
    }
}
