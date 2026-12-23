package liquibase.dbdoc;

import liquibase.util.StringUtil;

import java.io.FilterWriter;
import java.io.IOException;
import java.io.Writer;

/**
 * Writer that HTML-escapes everything written through it.
 */
class HtmlEscapingWriter extends FilterWriter {

    HtmlEscapingWriter(Writer out) {
        super(out);
    }

    @Override
    public void write(int c) throws IOException {
        out.write(StringUtil.escapeHtml(String.valueOf((char) c)));
    }

    @Override
    public void write(char[] cbuf, int off, int len) throws IOException {
        out.write(StringUtil.escapeHtml(new String(cbuf, off, len)));
    }

    @Override
    public void write(String str, int off, int len) throws IOException {
        out.write(StringUtil.escapeHtml(str.substring(off, off + len)));
    }
}
