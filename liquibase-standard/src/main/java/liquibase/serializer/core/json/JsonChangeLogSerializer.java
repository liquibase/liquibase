package liquibase.serializer.core.json;

import liquibase.changelog.ChangeLogChild;
import liquibase.GlobalConfiguration;
import liquibase.changelog.ChangeSet;
import liquibase.serializer.core.yaml.YamlChangeLogSerializer;
import liquibase.util.StringUtil;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.math.BigDecimal;

public class JsonChangeLogSerializer extends YamlChangeLogSerializer {

    @Override
    public <T extends ChangeLogChild> void write(List<T> children, OutputStream out) throws IOException {
        if (children == null) {
            children = Collections.emptyList();
        }
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, GlobalConfiguration.OUTPUT_FILE_ENCODING.getCurrentValue()));
        writer.write("{ \"databaseChangeLog\": [\n");
        int i = 0;
        for (T child : children) {
            String serialized = serialize(child, true);
            if (++i < children.size()) {
                serialized = serialized.replaceFirst("}\\s*$", "},\n");
            }
            writer.write(StringUtil.indent(serialized, 2));
            writer.write("\n");
        }
        writer.write("]}");
        writer.flush();
    }

    @Override
    public void append(ChangeSet changeSet, File changeLogFile) throws IOException {
        Map<String, Object> root = readChangeLogRoot(changeLogFile);
        Object childrenValue = root.get("databaseChangeLog");
        if (childrenValue != null && !(childrenValue instanceof List)) {
            throw new IOException("Changelog " + changeLogFile + " has a non-list databaseChangeLog value");
        }
        List<Object> children = (List<Object>) childrenValue;
        if (children == null) {
            children = new ArrayList<>();
            root.put("databaseChangeLog", children);
        }
        children.add(toMap(changeSet));

        if (changeLogFile.exists() && changeLogFile.length() > 0) {
            String existing = new String(java.nio.file.Files.readAllBytes(changeLogFile.toPath()),
                    GlobalConfiguration.OUTPUT_FILE_ENCODING.getCurrentValue());
            String item = toJson(toMap(changeSet));
            int[] array = findRootChangeLogArray(existing);
            if (array != null) {
                int arrayStart = array[0];
                int arrayEnd = array[1];
                boolean empty = existing.substring(arrayStart + 1, arrayEnd).trim().isEmpty();
                String before = existing.substring(0, arrayEnd).stripTrailing();
                writeAtomically(changeLogFile, before + (empty ? "" : ",") + "\n  " + item
                        + "\n" + existing.substring(arrayEnd));
                return;
            }
        }
        writeAtomically(changeLogFile, toJson(root));
    }

    private int[] findRootChangeLogArray(String text) {
        int depth = 0;
        boolean inString = false;
        boolean expectingKey = false;
        int stringDepth = 0;
        int keyStart = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                    if (stringDepth == 1 && expectingKey) {
                        String key = text.substring(keyStart + 1, i);
                        int cursor = i + 1;
                        while (cursor < text.length() && Character.isWhitespace(text.charAt(cursor))) {
                            cursor++;
                        }
                        if (key.equals("databaseChangeLog") && cursor < text.length() && text.charAt(cursor) == ':') {
                            cursor++;
                            while (cursor < text.length() && Character.isWhitespace(text.charAt(cursor))) {
                                cursor++;
                            }
                            if (cursor < text.length() && text.charAt(cursor) == '[') {
                                int end = findMatchingBracket(text, cursor);
                                if (end >= 0) {
                                    return new int[] {cursor, end};
                                }
                            }
                            return null;
                        }
                        expectingKey = false;
                    }
                }
                continue;
            }
            if (c == '"') {
                inString = true;
                stringDepth = depth;
                keyStart = i;
            } else if (c == '{') {
                depth++;
                if (depth == 1) {
                    expectingKey = true;
                }
            } else if (c == '}') {
                depth--;
            } else if (c == ',' && depth == 1) {
                expectingKey = true;
            } else if (c == ':' && depth == 1) {
                expectingKey = false;
            }
        }
        return null;
    }

    private int findMatchingBracket(String text, int start) {
        int depth = 0;
        boolean inString = false;
        boolean escape = false;
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (escape) {
                    escape = false;
                } else if (c == '\\') {
                    escape = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private String toJson(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).toPlainString();
        }
        if ((value instanceof Double && !Double.isFinite((Double) value))
                || (value instanceof Float && !Float.isFinite((Float) value))) {
            throw new IllegalArgumentException("Non-finite number cannot be serialized as JSON: " + value);
        }
        if (value instanceof Number) {
            String number = value.toString();
            if (number.matches("0[0-9]+")) {
                return new BigDecimal(number).toPlainString();
            }
            return number;
        }
        if (value instanceof Boolean) {
            return value.toString();
        }
        if (value instanceof java.util.Date) {
            return "\"" + escapeJson(new liquibase.util.ISODateFormat().format((java.util.Date) value)) + "\"";
        }
        if (value instanceof Map) {
            StringBuilder mapJson = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!first) {
                    mapJson.append(',');
                }
                first = false;
                mapJson.append('"').append(escapeJson(String.valueOf(entry.getKey()))).append("\":");
                mapJson.append(toJson(entry.getValue()));
            }
            return mapJson.append('}').toString();
        }
        if (value instanceof Iterable) {
            StringBuilder listJson = new StringBuilder("[");
            boolean first = true;
            for (Object item : (Iterable<?>) value) {
                if (!first) {
                    listJson.append(',');
                }
                first = false;
                listJson.append(toJson(item));
            }
            return listJson.append(']').toString();
        }
        return "\"" + escapeJson(value.toString()) + "\"";
    }

    private String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\': escaped.append("\\\\"); break;
                case '"': escaped.append("\\\""); break;
                case '\n': escaped.append("\\n"); break;
                case '\r': escaped.append("\\r"); break;
                case '\t': escaped.append("\\t"); break;
                case '\b': escaped.append("\\b"); break;
                case '\f': escaped.append("\\f"); break;
                default:
                    if (c < 0x20 || c == 0x85 || c == 0x2028 || c == 0x2029) {
                        escaped.append(String.format("\\u%04x", (int) c));
                    } else {
                        escaped.append(c);
                    }
            }
        }
        return escaped.toString();
    }

    @Override
    public String[] getValidFileExtensions() {
        return new String[]{
                "json"
        };
    }

}
