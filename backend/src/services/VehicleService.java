package services;

import dao.FineDao;
import dao.VehicleDao;
import model.Fine;
import model.PagedResult;
import model.User;
import model.Vehicle;
import util.AppException;
import util.JsonUtil;
import util.Validator;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * Business logic for searching, registering, and viewing vehicles and their fine histories.
 */
public class VehicleService {
    private final VehicleDao vehicleDao;
    private final FineDao fineDao;

    public VehicleService(VehicleDao vehicleDao, FineDao fineDao) {
        this.vehicleDao = vehicleDao;
        this.fineDao = fineDao;
    }

    public PagedResult<Vehicle> listVehicles(User user, String search, int page, int pageSize) {
        try {
            if ("OWNER".equals(user.getRole())) {
                List<Vehicle> owned = vehicleDao.listByOwnerUserId(user.getId());
                return new PagedResult<>(owned, 1, Math.max(1, owned.size()), owned.size());
            }
            int safePage = Math.max(1, page);
            int safeSize = Math.min(100, Math.max(1, pageSize));
            return vehicleDao.listAll(search, safePage, safeSize);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load vehicles.", e);
        }
    }

    public Map<String, Object> lookupByVehicleNumber(String rawNumber) {
        String normalized = Validator.validateVehicleNumber(rawNumber);
        try {
            Vehicle vehicle = vehicleDao.findByVehicleNumber(normalized);
            if (vehicle == null) {
                throw AppException.notFound("No vehicle found with number " + normalized + ".");
            }
            FineDao.FineFilter filter = new FineDao.FineFilter(
                    null, null, false, null, null, null, null, null, vehicle.getId()
            );
            PagedResult<Fine> fines = fineDao.listFines(filter, 1, 50);
            return JsonUtil.obj(
                    "vehicle", vehicle.toMap(),
                    "fines", fines.items().stream().map(Fine::toMap).toList(),
                    "totalFines", fines.totalItems()
            );
        } catch (SQLException e) {
            throw AppException.internal("Unable to look up vehicle.", e);
        }
    }

    public Vehicle getVehicleById(User user, long id) {
        try {
            Vehicle vehicle = vehicleDao.findById(id);
            if (vehicle == null) {
                throw AppException.notFound("Vehicle not found.");
            }
            assertCanAccessVehicle(user, vehicle);
            return vehicle;
        } catch (SQLException e) {
            throw AppException.internal("Unable to load vehicle.", e);
        }
    }

    public List<Fine> getVehicleFines(User user, long id) {
        try {
            Vehicle vehicle = vehicleDao.findById(id);
            if (vehicle == null) {
                throw AppException.notFound("Vehicle not found.");
            }
            assertCanAccessVehicle(user, vehicle);
            FineDao.FineFilter filter = new FineDao.FineFilter(
                    null, null, false, null, null, null, null, null, vehicle.getId()
            );
            return fineDao.listFines(filter, 1, 100).items();
        } catch (SQLException e) {
            throw AppException.internal("Unable to load vehicle fine history.", e);
        }
    }

    public Vehicle registerVehicle(String vehicleNumberRaw, String ownerNameRaw,
                                   String ownerPhoneRaw, String vehicleTypeRaw, String modelRaw) {
        String vehicleNumber = Validator.validateVehicleNumber(vehicleNumberRaw);
        String ownerName = Validator.requireNonBlank(ownerNameRaw, "Owner name", 120);
        String ownerPhone = Validator.validatePhone(ownerPhoneRaw);
        String vehicleType = Validator.requireNonBlank(vehicleTypeRaw, "Vehicle type", 50);
        String model = Validator.requireNonBlank(modelRaw, "Vehicle model", 100);

        try {
            if (vehicleDao.findByVehicleNumber(vehicleNumber) != null) {
                throw AppException.conflict("Vehicle " + vehicleNumber + " is already registered.");
            }
            return vehicleDao.create(vehicleNumber, ownerName, ownerPhone, vehicleType, model);
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("Vehicle " + vehicleNumber + " is already registered.");
            }
            throw AppException.internal("Unable to register vehicle.", e);
        }
    }

    /**
     * Links a vehicle to an OWNER account ONLY if the account phone matches vehicle.owner_phone.
     */
    public Vehicle linkVehicleByPhone(User owner, String vehicleNumberRaw) {
        if (!"OWNER".equals(owner.getRole())) {
            throw AppException.forbidden("Only vehicle owners can link vehicles to their account.");
        }
        String vehicleNumber = Validator.validateVehicleNumber(vehicleNumberRaw);
        try {
            Vehicle vehicle = vehicleDao.findByVehicleNumber(vehicleNumber);
            if (vehicle == null) {
                throw AppException.notFound("No vehicle found with number " + vehicleNumber + ".");
            }
            if (vehicle.getOwnerUserId() != null) {
                if (vehicle.getOwnerUserId().equals(owner.getId())) {
                    throw AppException.conflict("Vehicle " + vehicleNumber + " is already linked to your account.");
                }
                throw AppException.conflict("Vehicle " + vehicleNumber + " is already linked to another account.");
            }

            String accountPhone = Validator.normalizePhone(owner.getPhone());
            String registeredPhone = Validator.normalizePhone(vehicle.getOwnerPhone());
            if (!accountPhone.equals(registeredPhone)) {
                throw AppException.forbidden(
                        "Phone number mismatch. You can only link a vehicle registered to your account phone number."
                );
            }

            boolean linked = vehicleDao.linkToOwner(vehicle.getId(), owner.getId());
            if (!linked) {
                throw AppException.conflict("Vehicle " + vehicleNumber + " was already linked concurrently.");
            }
            return vehicleDao.findById(vehicle.getId());
        } catch (SQLException e) {
            throw AppException.internal("Unable to link vehicle.", e);
        }
    }

    private void assertCanAccessVehicle(User user, Vehicle vehicle) {
        if ("OWNER".equals(user.getRole())) {
            if (vehicle.getOwnerUserId() == null || !vehicle.getOwnerUserId().equals(user.getId())) {
                throw AppException.forbidden("You do not have access to this vehicle.");
            }
        }
    }
}
