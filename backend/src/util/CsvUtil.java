package util;

import java.util.List;

/**
 * RFC 4180 CSV generator with spreadsheet formula-injection neutralization.
 */
public final class CsvUtil {
    private CsvUtil() {
    }

    public static String buildCsv(List<String> headers, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder();
        appendRow(sb, headers.stream().map(h -> (Object) h).toList());
        for (List<Object> row : rows) {
            appendRow(sb, row);
        }
        return sb.toString();
    }

    private static void appendRow(StringBuilder sb, List<Object> values) {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(escapeCell(values.get(i)));
        }
        sb.append("\r\n");
    }

    private static String escapeCell(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        // Prevent CSV formula injection in Excel / LibreOffice / Google Sheets
        if (!text.isEmpty()) {
            char first = text.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                text = "'" + text;
            }
        }
        boolean needsQuotes = text.indexOf(',') >= 0 || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0;
        if (needsQuotes) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
