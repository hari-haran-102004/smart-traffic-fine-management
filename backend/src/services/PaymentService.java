package services;

import dao.PaymentDao;
import model.PagedResult;
import model.PaymentReceipt;
import model.User;
import util.AppException;

import java.sql.SQLException;
import java.util.Set;

/**
 * Business logic for simulated fine payments and receipt authorization.
 */
public class PaymentService {
    private static final Set<String> VALID_METHODS = Set.of("UPI", "CARD", "NETBANKING");

    private final PaymentDao paymentDao;

    public PaymentService(PaymentDao paymentDao) {
        this.paymentDao = paymentDao;
    }

    public PaymentReceipt payFine(User owner, Long fineId, String methodRaw) {
        if (!"OWNER".equals(owner.getRole())) {
            throw AppException.forbidden("Only vehicle owners can pay fines.");
        }
        if (fineId == null || fineId <= 0) {
            throw AppException.badRequest("A valid fine ID is required.");
        }
        String method = methodRaw == null ? "" : methodRaw.trim().toUpperCase();
        if (!VALID_METHODS.contains(method)) {
            throw AppException.badRequest("Invalid payment method. Choose UPI, CARD, or NETBANKING.");
        }

        try {
            PaymentDao.PayResult result = paymentDao.processSimulatedPayment(fineId, owner.getId(), method);
            return switch (result.outcome()) {
                case SUCCESS -> result.receipt();
                case NOT_FOUND -> throw AppException.notFound("Fine not found.");
                case FORBIDDEN -> throw AppException.forbidden("You can only pay fines for vehicles linked to your account.");
                case NOT_PENDING -> throw AppException.conflict(
                        "This fine cannot be paid because its status is " + result.currentStatus() + "."
                );
            };
        } catch (SQLException e) {
            if (e.getErrorCode() == 1062) {
                throw AppException.conflict("This fine has already been paid.");
            }
            throw AppException.internal("Unable to process simulated payment.", e);
        }
    }

    public PaymentReceipt getReceiptByPaymentId(User user, long paymentId) {
        try {
            PaymentReceipt receipt = paymentDao.findReceiptByPaymentId(paymentId);
            if (receipt == null) {
                throw AppException.notFound("Payment receipt not found.");
            }
            assertCanAccessReceipt(user, receipt);
            return receipt;
        } catch (SQLException e) {
            throw AppException.internal("Unable to load payment receipt.", e);
        }
    }

    public PaymentReceipt getReceiptByFineId(User user, long fineId) {
        try {
            PaymentReceipt receipt = paymentDao.findReceiptByFineId(fineId);
            if (receipt == null) {
                throw AppException.notFound("No payment receipt found for this fine.");
            }
            assertCanAccessReceipt(user, receipt);
            return receipt;
        } catch (SQLException e) {
            throw AppException.internal("Unable to load payment receipt.", e);
        }
    }

    public PagedResult<PaymentReceipt> listPayments(User user, int page, int pageSize) {
        Long ownerScope;
        if ("ADMIN".equals(user.getRole())) {
            ownerScope = null;
        } else if ("OWNER".equals(user.getRole())) {
            ownerScope = user.getId();
        } else {
            throw AppException.forbidden("Access denied.");
        }
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, pageSize));
        try {
            return paymentDao.listPayments(ownerScope, safePage, safeSize);
        } catch (SQLException e) {
            throw AppException.internal("Unable to load payment history.", e);
        }
    }

    private void assertCanAccessReceipt(User user, PaymentReceipt receipt) {
        switch (user.getRole()) {
            case "ADMIN" -> { /* allowed */ }
            case "OFFICER" -> {
                if (receipt.getOfficerId() != user.getId()) {
                    throw AppException.forbidden("You can only view receipts for fines you issued.");
                }
            }
            case "OWNER" -> {
                if (receipt.getOwnerUserId() == null || !receipt.getOwnerUserId().equals(user.getId())) {
                    throw AppException.forbidden("You can only view receipts for your linked vehicles.");
                }
            }
            default -> throw AppException.forbidden("Access denied.");
        }
    }
}
