package liquibase.dbdoc;

import liquibase.util.StringUtil;

import java.io.FilterWriter;
import java.io.IOException;
import java.io.Writer;

/**
 * Writer that HTML-escapes everything written through it.
 */
class HtmlEscapingWriter extends FilterWriter {

    /** First half of a surrogate pair that ended a write, held until the second half arrives. */
    private String pendingHighSurrogate = "";

    HtmlEscapingWriter(Writer out) {
        super(out);
    }

    @Override
    public void write(int c) throws IOException {
        writeEscaped(String.valueOf((char) c));
    }

    @Override
    public void write(char[] cbuf, int off, int len) throws IOException {
        writeEscaped(new String(cbuf, off, len));
    }

    @Override
    public void write(String str, int off, int len) throws IOException {
        writeEscaped(str.substring(off, off + len));
    }

    @Override
    public void close() throws IOException {
        out.write(StringUtil.escapeHtml(pendingHighSurrogate));
        pendingHighSurrogate = "";
        super.close();
    }

    private void writeEscaped(String text) throws IOException {
        if (text.isEmpty()) {
            return;
        }
        String toWrite = pendingHighSurrogate + text;
        pendingHighSurrogate = "";
        if (Character.isHighSurrogate(toWrite.charAt(toWrite.length() - 1))) {
            pendingHighSurrogate = toWrite.substring(toWrite.length() - 1);
            toWrite = toWrite.substring(0, toWrite.length() - 1);
        }
        out.write(StringUtil.escapeHtml(toWrite));
    }
}
