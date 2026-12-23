package util;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight, dependency-free JSON parser and serializer.
 */
public final class JsonUtil {
    private static final DateTimeFormatter ISO_DATE_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private JsonUtil() {
    }

    public static String stringify(Object value) {
        StringBuilder sb = new StringBuilder();
        writeValue(sb, value);
        return sb.toString();
    }

    public static Map<String, Object> parseObject(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw AppException.badRequest("Request body is empty.");
        }
        Object parsed = new Parser(json).parse();
        if (!(parsed instanceof Map<?, ?>)) {
            throw AppException.badRequest("Expected a JSON object.");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) parsed;
        return map;
    }

    public static Object parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw AppException.badRequest("JSON input is empty.");
        }
        return new Parser(json).parse();
    }

    public static String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof String s) {
            return s;
        }
        return String.valueOf(v);
    }

    public static Boolean getBoolean(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof String s) {
            if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        }
        throw AppException.badRequest("Field '" + key + "' must be a boolean.");
    }

    public static Long getLong(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            try {
                if (v instanceof BigDecimal bd) {
                    return bd.longValueExact();
                }
                return n.longValue();
            } catch (ArithmeticException e) {
                throw AppException.badRequest("Field '" + key + "' must be an integer.");
            }
        }
        if (v instanceof String s && !s.trim().isEmpty()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException e) {
                throw AppException.badRequest("Field '" + key + "' must be an integer.");
            }
        }
        throw AppException.badRequest("Field '" + key + "' must be an integer.");
    }

    public static BigDecimal getBigDecimal(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof BigDecimal bd) {
            return bd;
        }
        if (v instanceof Number n) {
            return new BigDecimal(n.toString());
        }
        if (v instanceof String s && !s.trim().isEmpty()) {
            try {
                return new BigDecimal(s.trim());
            } catch (NumberFormatException e) {
                throw AppException.badRequest("Field '" + key + "' must be a valid decimal number.");
            }
        }
        throw AppException.badRequest("Field '" + key + "' must be a valid number.");
    }

    public static Map<String, Object> obj(Object... keyValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("Expected even number of key/value arguments.");
        }
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
        }
        return map;
    }

    private static void writeValue(StringBuilder sb, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String s) {
            writeString(sb, s);
        } else if (value instanceof Boolean b) {
            sb.append(b ? "true" : "false");
        } else if (value instanceof BigDecimal bd) {
            sb.append(bd.toPlainString());
        } else if (value instanceof Number n) {
            if (n instanceof Double d && (d.isNaN() || d.isInfinite())) {
                sb.append("null");
            } else if (n instanceof Float f && (f.isNaN() || f.isInfinite())) {
                sb.append("null");
            } else {
                sb.append(n);
            }
        } else if (value instanceof LocalDateTime ldt) {
            writeString(sb, ldt.format(ISO_DATE_TIME));
        } else if (value instanceof LocalDate ld) {
            writeString(sb, ld.format(ISO_DATE));
        } else if (value instanceof Enum<?> e) {
            writeString(sb, e.name());
        } else if (value instanceof Map<?, ?> map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                writeString(sb, String.valueOf(entry.getKey()));
                sb.append(':');
                writeValue(sb, entry.getValue());
            }
            sb.append('}');
        } else if (value instanceof Collection<?> col) {
            sb.append('[');
            boolean first = true;
            for (Object item : col) {
                if (!first) sb.append(',');
                first = false;
                writeValue(sb, item);
            }
            sb.append(']');
        } else if (value.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(value);
            sb.append('[');
            for (int i = 0; i < len; i++) {
                if (i > 0) sb.append(',');
                writeValue(sb, java.lang.reflect.Array.get(value, i));
            }
            sb.append(']');
        } else {
            writeString(sb, String.valueOf(value));
        }
    }

    private static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }

    private static final class Parser {
        private static final int MAX_DEPTH = 32;
        private final String input;
        private int pos;

        Parser(String input) {
            this.input = input;
        }

        Object parse() {
            skipWhitespace();
            Object value = readValue(0);
            skipWhitespace();
            if (pos != input.length()) {
                throw AppException.badRequest("Invalid JSON: unexpected trailing characters.");
            }
            return value;
        }

        private Object readValue(int depth) {
            if (depth > MAX_DEPTH) {
                throw AppException.badRequest("Invalid JSON: nesting too deep.");
            }
            skipWhitespace();
            if (pos >= input.length()) {
                throw AppException.badRequest("Invalid JSON: unexpected end of input.");
            }
            char c = input.charAt(pos);
            return switch (c) {
                case '{' -> readObject(depth + 1);
                case '[' -> readArray(depth + 1);
                case '"' -> readString();
                case 't' -> readLiteral("true", Boolean.TRUE);
                case 'f' -> readLiteral("false", Boolean.FALSE);
                case 'n' -> readLiteral("null", null);
                default -> {
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        yield readNumber();
                    }
                    throw AppException.badRequest("Invalid JSON character at position " + pos + ".");
                }
            };
        }

        private Map<String, Object> readObject(int depth) {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // '{'
            skipWhitespace();
            if (pos < input.length() && input.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                if (pos >= input.length() || input.charAt(pos) != '"') {
                    throw AppException.badRequest("Invalid JSON object: expected string key.");
                }
                String key = readString();
                skipWhitespace();
                if (pos >= input.length() || input.charAt(pos) != ':') {
                    throw AppException.badRequest("Invalid JSON object: expected ':'.");
                }
                pos++;
                Object value = readValue(depth);
                map.put(key, value);
                skipWhitespace();
                if (pos >= input.length()) {
                    throw AppException.badRequest("Invalid JSON object: unterminated object.");
                }
                char sep = input.charAt(pos++);
                if (sep == '}') {
                    return map;
                }
                if (sep != ',') {
                    throw AppException.badRequest("Invalid JSON object: expected ',' or '}'.");
                }
            }
        }

        private List<Object> readArray(int depth) {
            List<Object> list = new ArrayList<>();
            pos++; // '['
            skipWhitespace();
            if (pos < input.length() && input.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(readValue(depth));
                skipWhitespace();
                if (pos >= input.length()) {
                    throw AppException.badRequest("Invalid JSON array: unterminated array.");
                }
                char sep = input.charAt(pos++);
                if (sep == ']') {
                    return list;
                }
                if (sep != ',') {
                    throw AppException.badRequest("Invalid JSON array: expected ',' or ']'.");
                }
            }
        }

        private String readString() {
            pos++; // opening '"'
            StringBuilder sb = new StringBuilder();
            while (pos < input.length()) {
                char c = input.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= input.length()) {
                        throw AppException.badRequest("Invalid JSON string escape.");
                    }
                    char esc = input.charAt(pos++);
                    switch (esc) {
                        case '"' -> sb.append('"');
                        case '\\' -> sb.append('\\');
                        case '/' -> sb.append('/');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > input.length()) {
                                throw AppException.badRequest("Invalid unicode escape in JSON.");
                            }
                            String hex = input.substring(pos, pos + 4);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                            } catch (NumberFormatException e) {
                                throw AppException.badRequest("Invalid unicode escape in JSON.");
                            }
                            pos += 4;
                        }
                        default -> throw AppException.badRequest("Invalid escape sequence in JSON.");
                    }
                } else if (c < 0x20) {
                    throw AppException.badRequest("Invalid control character in JSON string.");
                } else {
                    sb.append(c);
                }
            }
            throw AppException.badRequest("Invalid JSON: unterminated string.");
        }

        private Object readNumber() {
            int start = pos;
            if (input.charAt(pos) == '-') pos++;
            if (pos >= input.length() || !Character.isDigit(input.charAt(pos))) {
                throw AppException.badRequest("Invalid JSON number.");
            }
            if (input.charAt(pos) == '0') {
                pos++;
            } else {
                while (pos < input.length() && Character.isDigit(input.charAt(pos))) pos++;
            }
            boolean isDecimal = false;
            if (pos < input.length() && input.charAt(pos) == '.') {
                isDecimal = true;
                pos++;
                if (pos >= input.length() || !Character.isDigit(input.charAt(pos))) {
                    throw AppException.badRequest("Invalid JSON decimal number.");
                }
                while (pos < input.length() && Character.isDigit(input.charAt(pos))) pos++;
            }
            if (pos < input.length() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
                isDecimal = true;
                pos++;
                if (pos < input.length() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) pos++;
                if (pos >= input.length() || !Character.isDigit(input.charAt(pos))) {
                    throw AppException.badRequest("Invalid JSON exponent.");
                }
                while (pos < input.length() && Character.isDigit(input.charAt(pos))) pos++;
            }
            String token = input.substring(start, pos);
            try {
                if (isDecimal) {
                    return new BigDecimal(token);
                }
                return Long.parseLong(token);
            } catch (NumberFormatException e) {
                return new BigDecimal(token);
            }
        }

        private Object readLiteral(String literal, Object value) {
            if (input.startsWith(literal, pos)) {
                pos += literal.length();
                return value;
            }
            throw AppException.badRequest("Invalid JSON literal at position " + pos + ".");
        }

        private void skipWhitespace() {
            while (pos < input.length()) {
                char c = input.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                    pos++;
                } else {
                    break;
                }
            }
        }
    }
}
