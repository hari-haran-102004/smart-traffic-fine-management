package model;

import util.JsonUtil;

import java.util.Map;

/**
 * Domain model representing a row in the vehicles table.
 */
public class Vehicle {
    private final long id;
    private final String vehicleNumber;
    private final String ownerName;
    private final String ownerPhone;
    private final Long ownerUserId;
    private final String vehicleType;
    private final String model;

    public Vehicle(long id, String vehicleNumber, String ownerName, String ownerPhone,
                   Long ownerUserId, String vehicleType, String model) {
        this.id = id;
        this.vehicleNumber = vehicleNumber;
        this.ownerName = ownerName;
        this.ownerPhone = ownerPhone;
        this.ownerUserId = ownerUserId;
        this.vehicleType = vehicleType;
        this.model = model;
    }

    public long getId() {
        return id;
    }

    public String getVehicleNumber() {
        return vehicleNumber;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getOwnerPhone() {
        return ownerPhone;
    }

    public Long getOwnerUserId() {
        return ownerUserId;
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public String getModel() {
        return model;
    }

    public Map<String, Object> toMap() {
        return JsonUtil.obj(
                "id", id,
                "vehicleNumber", vehicleNumber,
                "ownerName", ownerName,
                "ownerPhone", ownerPhone,
                "ownerUserId", ownerUserId,
                "vehicleType", vehicleType,
                "model", model
        );
    }
}
