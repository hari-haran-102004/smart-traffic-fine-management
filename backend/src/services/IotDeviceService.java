package services;

import dao.IotDeviceDao;
import dao.ViolationTypeDao;
import model.IotDevice;
import model.ViolationType;
import util.ApiKeyUtil;
import util.AppException;
import util.Validator;

import java.sql.SQLException;
import java.util.List;

/**
 * Business logic for registering, editing, rotating keys, and authenticating IoT camera devices.
 */
public class IotDeviceService {
    private final IotDeviceDao deviceDao;
    private final ViolationTypeDao violationTypeDao;

    public record DeviceWithKey(IotDevice device, String plainApiKey) {
    }

    public IotDeviceService(IotDeviceDao deviceDao, ViolationTypeDao violationTypeDao) {
        this.deviceDao = deviceDao;
        this.violationTypeDao = violationTypeDao;
    }

    public List<IotDevice> listDevices(boolean activeOnly) {
        try {
            return deviceDao.listAll(activeOnly);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load IoT devices.", e);
        }
    }

    public DeviceWithKey registerDevice(String nameRaw, String locationRaw, Long violationTypeId) {
        String name = Validator.requireNonBlank(nameRaw, "Device name", 120);
        String location = Validator.requireNonBlank(locationRaw, "Device location", 200);
        if (violationTypeId == null || violationTypeId <= 0) {
            throw AppException.badRequest("Default violation type is required.");
        }

        try {
            ViolationType vt = violationTypeDao.findById(violationTypeId);
            if (vt == null || !vt.isActive()) {
                throw AppException.badRequest("Selected violation type is invalid or inactive.");
            }
            ApiKeyUtil.GeneratedKey key = ApiKeyUtil.generateDeviceKey();
            IotDevice device = deviceDao.create(name, location, vt.getId(), key.sha256Hash(), key.prefix());
            return new DeviceWithKey(device, key.plainKey());
        } catch (SQLException e) {
            throw AppException.internal("Unable to register IoT device.", e);
        }
    }

    public IotDevice updateDevice(long id, String nameRaw, String locationRaw, Long violationTypeId) {
        String name = Validator.requireNonBlank(nameRaw, "Device name", 120);
        String location = Validator.requireNonBlank(locationRaw, "Device location", 200);
        if (violationTypeId == null || violationTypeId <= 0) {
            throw AppException.badRequest("Default violation type is required.");
        }
        try {
            if (deviceDao.findById(id) == null) {
                throw AppException.notFound("Device not found.");
            }
            ViolationType vt = violationTypeDao.findById(violationTypeId);
            if (vt == null || !vt.isActive()) {
                throw AppException.badRequest("Selected violation type is invalid or inactive.");
            }
            IotDevice updated = deviceDao.update(id, name, location, vt.getId());
            if (updated == null) throw AppException.notFound("Device not found.");
            return updated;
        } catch (SQLException e) {
            throw AppException.internal("Unable to update IoT device.", e);
        }
    }

    public IotDevice setDeviceActive(long id, boolean active) {
        try {
            IotDevice updated = deviceDao.updateActive(id, active);
            if (updated == null) throw AppException.notFound("Device not found.");
            return updated;
        } catch (SQLException e) {
            throw AppException.internal("Unable to update device status.", e);
        }
    }

    public DeviceWithKey rotateDeviceKey(long id) {
        try {
            if (deviceDao.findById(id) == null) {
                throw AppException.notFound("Device not found.");
            }
            ApiKeyUtil.GeneratedKey key = ApiKeyUtil.generateDeviceKey();
            IotDevice updated = deviceDao.rotateKey(id, key.sha256Hash(), key.prefix());
            return new DeviceWithKey(updated, key.plainKey());
        } catch (SQLException e) {
            throw AppException.internal("Unable to rotate device API key.", e);
        }
    }

    public IotDevice authenticateByApiKey(String plainKey) {
        if (plainKey == null || plainKey.trim().isEmpty()) {
            throw AppException.unauthorized("Missing X-Device-Key header.");
        }
        String hash = ApiKeyUtil.sha256Hex(plainKey.trim());
        try {
            IotDevice device = deviceDao.findByApiKeyHash(hash);
            if (device == null) {
                throw AppException.unauthorized("Invalid device API key.");
            }
            if (!device.isActive()) {
                throw AppException.forbidden("This device has been deactivated.");
            }
            deviceDao.touchLastSeen(device.getId());
            return device;
        } catch (SQLException e) {
            throw AppException.internal("Unable to verify device API key.", e);
        }
    }
}
