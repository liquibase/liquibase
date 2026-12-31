package liquibase.serializer.core.yaml;

import liquibase.changelog.ChangeLogChild;
import liquibase.changelog.ChangeSet;
import liquibase.GlobalConfiguration;
import liquibase.serializer.ChangeLogSerializer;
import liquibase.serializer.LiquibaseSerializable;

import java.io.*;
import java.util.*;

public class YamlChangeLogSerializer extends YamlSerializer implements ChangeLogSerializer {

    @Override
    protected Comparator<String> getComparator(LiquibaseSerializable object) {
        if (object instanceof ChangeSet) {
            return new ChangeSetComparator();
        } else {
            return super.getComparator(object);
        }
    }

    @Override
    public <T extends ChangeLogChild> void write(List<T> children, OutputStream out) throws IOException {
        List<Object> maps = new ArrayList<>();
        for (T child : children) {
            maps.add(toMap(child));
        }
        Map<String, Object> containerMap = new HashMap<>();
        containerMap.put("databaseChangeLog", maps);

        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, GlobalConfiguration.OUTPUT_FILE_ENCODING.getCurrentValue()));
        writer.write(yaml.dumpAsMap(containerMap));
        writer.write("\n");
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
            java.util.regex.Matcher rootKey = java.util.regex.Pattern
                    .compile("(?m)^databaseChangeLog[ \\t]*:")
                    .matcher(existing);
            if (rootKey.find()) {
                int valueStart = rootKey.end();
                while (valueStart < existing.length()
                        && (existing.charAt(valueStart) == ' ' || existing.charAt(valueStart) == '\t')) {
                    valueStart++;
                }
                char valueChar = valueStart < existing.length() ? existing.charAt(valueStart) : '\n';
                if (valueChar == '[') {
                    org.yaml.snakeyaml.DumperOptions flowOptions = new org.yaml.snakeyaml.DumperOptions();
                    flowOptions.setDefaultFlowStyle(org.yaml.snakeyaml.DumperOptions.FlowStyle.FLOW);
                    org.yaml.snakeyaml.Yaml flowYaml = new org.yaml.snakeyaml.Yaml(
                            new org.yaml.snakeyaml.constructor.SafeConstructor(
                                    liquibase.parser.core.yaml.YamlParser.createLoaderOptions()),
                            getLiquibaseRepresenter(flowOptions), flowOptions, getLiquibaseResolver());
                    String flowItem = flowYaml.dump(toMap(changeSet)).trim();
                    int arrayEnd = findFlowArrayEnd(existing);
                    if (arrayEnd < 0) {
                        throw new IOException("Could not find the end of the databaseChangeLog flow list");
                    }
                    String before = existing.substring(0, arrayEnd).stripTrailing();
                    boolean empty = existing.substring(valueStart, arrayEnd).replace("[", "").trim().isEmpty();
                    writeAtomically(changeLogFile, before + (empty ? "" : ",") + " " + flowItem + existing.substring(arrayEnd));
                    return;
                } else if (valueChar == '\n' || valueChar == '\r' || valueChar == '#') {
                    MatcherAndItem block = blockAppend(existing, rootKey, toMap(changeSet));
                    writeAtomically(changeLogFile, block.text);
                    return;
                } else {
                    throw new IOException("Unsupported databaseChangeLog value shape in " + changeLogFile);
                }
            }
            // No textual anchor: the file has no databaseChangeLog key at all (comment-only file,
            // other root keys, or an unusual shape). Appending a bare list item would attach it to
            // an unrelated key or leave it without a list header, so rebuild from the parsed model.
            writeAtomically(changeLogFile, yaml.dumpAsMap(root) + "\n");
            return;
        }
        writeAtomically(changeLogFile, yaml.dumpAsMap(root) + "\n");
    }

    private MatcherAndItem blockAppend(String existing, java.util.regex.Matcher rootKey, Object changeSetMap) {
        String item = yaml.dump(Collections.singletonList(changeSetMap)).trim();
        int lineEnd = existing.indexOf('\n', rootKey.end());
        if (lineEnd < 0) {
            lineEnd = existing.length() - 1;
        }
        int indent = 2;
        boolean indentCaptured = false;
        int insertion = existing.length();
        int cursor = lineEnd + 1;
        while (cursor <= existing.length()) {
            int nextLine = existing.indexOf('\n', cursor);
            String line = existing.substring(cursor, nextLine < 0 ? existing.length() : nextLine);
            String stripped = line.stripLeading();
            if (!stripped.isEmpty() && !stripped.startsWith("#")) {
                // a block list item belongs to the root list even at column 0 (that is what
                // write() produces); deeper items are nested inside changeSet entries and must
                // not set the indentation of the new item
                if (stripped.startsWith("- ")) {
                    if (!indentCaptured) {
                        int leading = line.length() - stripped.length();
                        indent = leading;
                        indentCaptured = true;
                    }
                } else if (!line.startsWith(" ") && !line.startsWith("\t")) {
                    insertion = cursor;
                    break;
                }
            }
            if (nextLine < 0) {
                break;
            }
            cursor = nextLine + 1;
        }
        String prefix = " ".repeat(indent);
        String indentedItem = item.lines().map(line -> prefix + line).collect(java.util.stream.Collectors.joining("\n"));
        String before = existing.substring(0, insertion).stripTrailing();
        String after = existing.substring(insertion).stripLeading();
        String text = before + "\n" + indentedItem + "\n" + (after.isEmpty() ? "" : after);
        return new MatcherAndItem(text);
    }

    private static class MatcherAndItem {
        private final String text;
        MatcherAndItem(String text) { this.text = text; }
    }

    private int findFlowArrayEnd(String text) {
        java.util.regex.Matcher keyMatcher = java.util.regex.Pattern
                .compile("(?m)^databaseChangeLog[ \\t]*:")
                .matcher(text);
        if (!keyMatcher.find()) {
            return -1;
        }
        int arrayStart = text.indexOf('[', keyMatcher.end());
        if (arrayStart < 0) {
            return -1;
        }
        int depth = 0;
        char quote = 0;
        for (int i = arrayStart; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '#') {
                int newline = text.indexOf('\n', i);
                if (newline < 0) {
                    return -1;
                }
                i = newline;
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

    protected Map<String, Object> readChangeLogRoot(File changeLogFile) throws IOException {
        Map<String, Object> root;
        if (changeLogFile.exists() && changeLogFile.length() > 0) {
            try (InputStream in = new FileInputStream(changeLogFile);
                 Reader reader = new InputStreamReader(in,
                    GlobalConfiguration.OUTPUT_FILE_ENCODING.getCurrentValue())) {
                Object loaded = yaml.load(reader);
                if (loaded != null && !(loaded instanceof Map)) {
                    throw new IOException("Changelog " + changeLogFile + " must contain a map at the root");
                }
                root = (Map<String, Object>) loaded;
            }
        } else {
            root = new LinkedHashMap<>();
        }
        return root == null ? new LinkedHashMap<>() : root;
    }

    protected void writeAtomically(File target, String content) throws IOException {
        java.nio.file.Path targetPath = target.getAbsoluteFile().toPath();
        if (java.nio.file.Files.isSymbolicLink(targetPath)) {
            targetPath = targetPath.toRealPath();
        }
        File absoluteTarget = targetPath.toFile();
        File directory = absoluteTarget.getParentFile();
        if (directory == null) {
            directory = new File(".");
        }
        File tempFile = File.createTempFile(absoluteTarget.getName() + ".", ".tmp", directory);
        try {
            if (absoluteTarget.exists()) {
                try {
                    java.nio.file.Files.setPosixFilePermissions(tempFile.toPath(),
                            java.nio.file.Files.getPosixFilePermissions(absoluteTarget.toPath()));
                } catch (UnsupportedOperationException | IOException ignored) {
                    // Non-POSIX filesystem: keep the platform default permissions.
                }
            }
            try (OutputStream out = new FileOutputStream(tempFile);
                 Writer writer = new BufferedWriter(new OutputStreamWriter(out,
                    GlobalConfiguration.OUTPUT_FILE_ENCODING.getCurrentValue()))) {
                writer.write(content);
            }
            java.nio.file.Files.move(tempFile.toPath(), absoluteTarget.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            java.nio.file.Files.move(tempFile.toPath(), absoluteTarget.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }
    }



    private static class ChangeSetComparator implements Comparator<String> {
        private static final Map<String, Integer> order = new HashMap<>();

        static {
            order.put("id", 1);
            order.put("author", 2);
            order.put("changes", Integer.MAX_VALUE);
        }

        @Override
        public int compare(String o1, String o2) {
            Integer o1Order = order.get(o1);
            if (o1Order == null) {
                o1Order = 10;
            }

            Integer o2Order = order.get(o2);
            if (o2Order == null) {
                o2Order = 10;
            }

            int orderCompare = o1Order.compareTo(o2Order);

            if (orderCompare == 0) {
                return o1.compareTo(o2);
            }
            return orderCompare;
        }
    }

    @Override
    public int getPriority() {
        return PRIORITY_DEFAULT;
    }
}
