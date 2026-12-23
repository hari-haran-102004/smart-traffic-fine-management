package services;

import dao.ReportDao;
import util.AppException;
import util.CsvUtil;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Business logic for administrative reporting, date-range validation, and CSV export generation.
 */
public class ReportService {
    private final ReportDao reportDao;

    public record CsvExport(String filename, byte[] content) {
    }

    public ReportService(ReportDao reportDao) {
        this.reportDao = reportDao;
    }

    public Map<String, Object> getSummary(String fromRaw, String toRaw) {
        DateRange range = parseDateRange(fromRaw, toRaw);
        try {
            return reportDao.getSummary(range.from(), range.to());
        } catch (SQLException e) {
            throw AppException.internal("Unable to generate summary report.", e);
        }
    }

    public List<Map<String, Object>> getByViolation(String fromRaw, String toRaw) {
        DateRange range = parseDateRange(fromRaw, toRaw);
        try {
            return reportDao.getByViolation(range.from(), range.to());
        } catch (SQLException e) {
            throw AppException.internal("Unable to generate violation breakdown report.", e);
        }
    }

    public List<Map<String, Object>> getOfficerActivity(String fromRaw, String toRaw) {
        DateRange range = parseDateRange(fromRaw, toRaw);
        try {
            return reportDao.getOfficerActivity(range.from(), range.to());
        } catch (SQLException e) {
            throw AppException.internal("Unable to generate officer activity report.", e);
        }
    }

    public List<Map<String, Object>> getRepeatOffenders(String fromRaw, String toRaw, int minFines) {
        DateRange range = parseDateRange(fromRaw, toRaw);
        int safeMin = validateMinFines(minFines);
        try {
            return reportDao.getRepeatOffenders(range.from(), range.to(), safeMin);
        } catch (SQLException e) {
            throw AppException.internal("Unable to generate repeat offenders report.", e);
        }
    }

    public CsvExport exportCsv(String typeRaw, String fromRaw, String toRaw, int minFines) {
        String type = typeRaw == null ? "" : typeRaw.trim().toLowerCase();
        DateRange range = parseDateRange(fromRaw, toRaw);
        String csv;
        String filename;

        try {
            switch (type) {
                case "summary" -> {
                    Map<String, Object> s = reportDao.getSummary(range.from(), range.to());
                    csv = CsvUtil.buildCsv(
                            List.of("Metric", "Value"),
                            List.of(
                                    List.of("From Date", str(s.get("from"))),
                                    List.of("To Date", str(s.get("to"))),
                                    List.of("Total Fines", s.get("totalFines")),
                                    List.of("Paid Count", s.get("paidCount")),
                                    List.of("Total Collected", s.get("totalCollected")),
                                    List.of("Pending Count", s.get("pendingCount")),
                                    List.of("Total Pending", s.get("totalPending")),
                                    List.of("Overdue Count", s.get("overdueCount")),
                                    List.of("Total Overdue", s.get("totalOverdue")),
                                    List.of("Cancelled Count", s.get("cancelledCount")),
                                    List.of("Total Cancelled", s.get("totalCancelled"))
                            )
                    );
                    filename = "trafficfine-summary-report.csv";
                }
                case "fines" -> {
                    List<List<Object>> rows = reportDao.getFinesExportRows(range.from(), range.to());
                    csv = CsvUtil.buildCsv(
                            List.of("Challan Number", "Vehicle Number", "Owner Name", "Owner Phone",
                                    "Violation Code", "Violation Name", "Officer Name", "Badge Number",
                                    "Amount", "Location", "Violation Time", "Due Date", "Status",
                                    "Cancel Reason", "Receipt Number", "Payment Method", "Paid At"),
                            rows
                    );
                    filename = "trafficfine-fines-report.csv";
                }
                case "by-violation" -> {
                    List<Map<String, Object>> data = reportDao.getByViolation(range.from(), range.to());
                    List<List<Object>> rows = new ArrayList<>();
                    for (Map<String, Object> r : data) {
                        rows.add(List.of(
                                str(r.get("code")), str(r.get("name")), r.get("currentRate"),
                                r.get("totalFines"), r.get("totalBilled"), r.get("collectedAmount"),
                                r.get("pendingAmount"), r.get("cancelledCount")
                        ));
                    }
                    csv = CsvUtil.buildCsv(
                            List.of("Code", "Violation Name", "Current Rate", "Total Fines",
                                    "Total Billed", "Collected Amount", "Pending Amount", "Cancelled Count"),
                            rows
                    );
                    filename = "trafficfine-by-violation-report.csv";
                }
                case "officer-activity" -> {
                    List<Map<String, Object>> data = reportDao.getOfficerActivity(range.from(), range.to());
                    List<List<Object>> rows = new ArrayList<>();
                    for (Map<String, Object> r : data) {
                        rows.add(List.of(
                                str(r.get("fullName")), str(r.get("badgeNumber")),
                                Boolean.TRUE.equals(r.get("active")) ? "ACTIVE" : "INACTIVE",
                                r.get("totalIssued"), r.get("paidCount"), r.get("pendingCount"),
                                r.get("cancelledCount"), r.get("collectedAmount"), r.get("pendingAmount")
                        ));
                    }
                    csv = CsvUtil.buildCsv(
                            List.of("Officer Name", "Badge Number", "Status", "Total Issued",
                                    "Paid Count", "Pending Count", "Cancelled Count",
                                    "Collected Amount", "Pending Amount"),
                            rows
                    );
                    filename = "trafficfine-officer-activity-report.csv";
                }
                case "repeat-offenders" -> {
                    int safeMin = validateMinFines(minFines);
                    List<Map<String, Object>> data = reportDao.getRepeatOffenders(range.from(), range.to(), safeMin);
                    List<List<Object>> rows = new ArrayList<>();
                    for (Map<String, Object> r : data) {
                        rows.add(List.of(
                                str(r.get("vehicleNumber")), str(r.get("ownerName")), str(r.get("ownerPhone")),
                                str(r.get("vehicleType")), r.get("totalFines"), r.get("unpaidCount"),
                                r.get("totalAmount"), r.get("unpaidAmount")
                        ));
                    }
                    csv = CsvUtil.buildCsv(
                            List.of("Vehicle Number", "Owner Name", "Owner Phone", "Vehicle Type",
                                    "Total Fines", "Unpaid Count", "Total Amount", "Unpaid Amount"),
                            rows
                    );
                    filename = "trafficfine-repeat-offenders-report.csv";
                }
                default -> throw AppException.badRequest(
                        "Invalid report export type. Use summary, fines, by-violation, officer-activity, or repeat-offenders."
                );
            }
        } catch (SQLException e) {
            throw AppException.internal("Unable to export CSV report.", e);
        }

        return new CsvExport(filename, csv.getBytes(StandardCharsets.UTF_8));
    }

    private record DateRange(LocalDate from, LocalDate to) {
    }

    private DateRange parseDateRange(String fromRaw, String toRaw) {
        LocalDate from = parseOptionalDate(fromRaw, "from");
        LocalDate to = parseOptionalDate(toRaw, "to");
        if (from != null && to != null && from.isAfter(to)) {
            throw AppException.badRequest("'From' date cannot be after 'To' date.");
        }
        return new DateRange(from, to);
    }

    private LocalDate parseOptionalDate(String raw, String label) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw AppException.badRequest("Invalid '" + label + "' date format. Use YYYY-MM-DD.");
        }
    }

    private int validateMinFines(int minFines) {
        if (minFines < 2 || minFines > 100) {
            throw AppException.badRequest("Parameter 'minFines' must be between 2 and 100.");
        }
        return minFines;
    }

    private String str(Object v) {
        return v == null ? "" : String.valueOf(v);
    }
}
