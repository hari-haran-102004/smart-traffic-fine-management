package model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Enriched payment and receipt view combining payments, fines, vehicles, violation types, and officer info.
 */
public class PaymentReceipt {
    private final long paymentId;
    private final long fineId;
    private final String receiptNumber;
    private final BigDecimal amount;
    private final String method;
    private final LocalDateTime paidAt;

    private final String challanNumber;
    private final String location;
    private final LocalDateTime violationTime;
    private final LocalDate dueDate;
    private final String fineStatus;

    private final String vehicleNumber;
    private final String vehicleType;
    private final String vehicleModel;
    private final String ownerName;
    private final String ownerPhone;
    private final Long ownerUserId;

    private final String violationCode;
    private final String violationName;

    private final long officerId;
    private final String officerName;
    private final String officerBadge;

    public PaymentReceipt(long paymentId, long fineId, String receiptNumber, BigDecimal amount,
                          String method, LocalDateTime paidAt, String challanNumber, String location,
                          LocalDateTime violationTime, LocalDate dueDate, String fineStatus,
                          String vehicleNumber, String vehicleType, String vehicleModel,
                          String ownerName, String ownerPhone, Long ownerUserId,
                          String violationCode, String violationName,
                          long officerId, String officerName, String officerBadge) {
        this.paymentId = paymentId;
        this.fineId = fineId;
        this.receiptNumber = receiptNumber;
        this.amount = amount;
        this.method = method;
        this.paidAt = paidAt;
        this.challanNumber = challanNumber;
        this.location = location;
        this.violationTime = violationTime;
        this.dueDate = dueDate;
        this.fineStatus = fineStatus;
        this.vehicleNumber = vehicleNumber;
        this.vehicleType = vehicleType;
        this.vehicleModel = vehicleModel;
        this.ownerName = ownerName;
        this.ownerPhone = ownerPhone;
        this.ownerUserId = ownerUserId;
        this.violationCode = violationCode;
        this.violationName = violationName;
        this.officerId = officerId;
        this.officerName = officerName;
        this.officerBadge = officerBadge;
    }

    public long getPaymentId() { return paymentId; }
    public long getFineId() { return fineId; }
    public String getReceiptNumber() { return receiptNumber; }
    public Long getOwnerUserId() { return ownerUserId; }
    public long getOfficerId() { return officerId; }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("paymentId", paymentId);
        map.put("fineId", fineId);
        map.put("receiptNumber", receiptNumber);
        map.put("amount", amount);
        map.put("method", method);
        map.put("paidAt", paidAt);
        map.put("challanNumber", challanNumber);
        map.put("location", location);
        map.put("violationTime", violationTime);
        map.put("dueDate", dueDate);
        map.put("fineStatus", fineStatus);
        map.put("vehicleNumber", vehicleNumber);
        map.put("vehicleType", vehicleType);
        map.put("vehicleModel", vehicleModel);
        map.put("ownerName", ownerName);
        map.put("ownerPhone", ownerPhone);
        map.put("violationCode", violationCode);
        map.put("violationName", violationName);
        map.put("officerName", officerName);
        map.put("officerBadge", officerBadge);
        map.put("simulated", true);
        return map;
    }
}
