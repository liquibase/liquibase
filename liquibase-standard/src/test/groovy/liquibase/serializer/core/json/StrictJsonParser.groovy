package liquibase.serializer.core.json

class StrictJsonParser {

    static Object parse(String text) {
        Parser parser = new Parser(text)
        Object value = parser.value()
        parser.skipWhitespace()
        if (!parser.atEnd()) {
            throw new IllegalArgumentException("Unexpected trailing JSON at " + parser.position())
        }
        return value
    }

    private static class Parser {
        private final String text
        private int index

        Parser(String text) { this.text = text }

        boolean atEnd() { index >= text.length() }
        int position() { index }

        Object value() {
            skipWhitespace()
            if (atEnd()) throw error("Unexpected end of JSON")
            char c = text.charAt(index)
            if (c == '{') return object()
            if (c == '[') return array()
            if (c == '"') return string()
            if (text.startsWith("true", index)) { index += 4; return true }
            if (text.startsWith("false", index)) { index += 5; return false }
            if (text.startsWith("null", index)) { index += 4; return null }
            return number()
        }

        Map<String, Object> object() {
            Map<String, Object> result = new LinkedHashMap<>()
            expect('{'); skipWhitespace()
            if (peek('}')) { index++; return result }
            while (true) {
                skipWhitespace()
                if (!peek('"')) throw error("Object key must be a quoted string")
                String key = string()
                skipWhitespace(); expect(':')
                result.put(key, value())
                skipWhitespace()
                if (peek('}')) { index++; return result }
                expect(',')
            }
        }

        List<Object> array() {
            List<Object> result = new ArrayList<>()
            expect('['); skipWhitespace()
            if (peek(']')) { index++; return result }
            while (true) {
                result.add(value())
                skipWhitespace()
                if (peek(']')) { index++; return result }
                expect(',')
            }
        }

        String string() {
            expect('"')
            StringBuilder result = new StringBuilder()
            while (!atEnd()) {
                char c = text.charAt(index++)
                if (c == '"') return result.toString()
                if (c < 0x20) throw error("Raw control character in JSON string")
                if (c != '\\') { result.append(c); continue }
                if (atEnd()) throw error("Unterminated escape")
                char escape = text.charAt(index++)
                switch (escape) {
                    case '"': result.append('"'); break
                    case '\\': result.append('\\'); break
                    case '/': result.append('/'); break
                    case 'b': result.append('\b'); break
                    case 'f': result.append('\f'); break
                    case 'n': result.append('\n'); break
                    case 'r': result.append('\r'); break
                    case 't': result.append('\t'); break
                    case 'u':
                        if (index + 4 > text.length()) throw error("Short unicode escape")
                        String hex = text.substring(index, index + 4)
                        if (!(hex ==~ /[0-9A-Fa-f]{4}/)) throw error("Invalid unicode escape")
                        result.append((char) Integer.parseInt(hex, 16))
                        index += 4
                        break
                    default: throw error("Invalid escape")
                }
            }
            throw error("Unterminated string")
        }

        Object number() {
            int start = index
            while (!atEnd() && (int) "-+0123456789.eE".indexOf((int) text.charAt(index)) >= 0) index++
            String token = text.substring(start, index)
            if (token.isEmpty()) throw error("Expected JSON value")
            // JSON rejects forms BigDecimal would otherwise accept, such as 1., 01 or +1
            if (!(token ==~ /-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?/)) throw error("Invalid JSON number")
            return new BigDecimal(token)
        }

        void skipWhitespace() {
            while (!atEnd() && (text.charAt(index) == ' ' || text.charAt(index) == '\n' ||
                    text.charAt(index) == '\r' || text.charAt(index) == '\t')) {
                index++
            }
        }

        boolean peek(String c) { !atEnd() && text.charAt(index) == c.charAt(0) }
        void expect(String c) {
            if (atEnd() || text.charAt(index) != c.charAt(0)) throw error("Expected '" + c + "'")
            index++
        }
        IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at " + index)
        }
    }
}
