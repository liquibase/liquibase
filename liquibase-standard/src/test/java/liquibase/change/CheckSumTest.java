package liquibase.change;

import liquibase.ChecksumVersion;
import org.junit.Test;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.*;
import static org.junit.Assert.*;

public class CheckSumTest {

    @Test
    public void parse() {
        String checksumString = "3:asdf";
        CheckSum checkSum = CheckSum.parse(checksumString);
        assertThat(checkSum).isNotNull();
        assertEquals(3, checkSum.getVersion());
        assertEquals(checksumString, checkSum.toString());
    }

    @Test
    public void parse_null() {
        assertNull(CheckSum.parse(null));
    }

    @Test
    public void parse_emptyString() {
        assertNull(CheckSum.parse(""));
    }

    @Test
    public void parse_v1() {
        CheckSum checkSum = CheckSum.parse("asdf");
        assertThat(checkSum).isNotNull();
        assertEquals(1, checkSum.getVersion());
        assertEquals("asdf", checkSum.getStoredCheckSum());
        assertEquals("1:asdf", checkSum.toString());
    }

    @Test
    public void getCurrentVersion() {
        assertEquals(ChecksumVersion.V9, ChecksumVersion.latest());
    }

    @Test
    public void compute_String() {
        String valueToHash = "asdf";
        CheckSum checkSum = CheckSum.compute(valueToHash);
        assertEquals(ChecksumVersion.latest().getVersion(), checkSum.getVersion());
        assertThat(checkSum.toString()).isNotEqualTo(valueToHash);
        assertThat(checkSum.toString()).matches(ChecksumVersion.latest().getVersion() + ":\\w{32}");
    }

    @Test
    public void compute_String_shouldIgnoreUnknownUnicodeChar() {
        CheckSum checkSum1 = CheckSum.compute("asdfa");
        CheckSum checkSum2 = CheckSum.compute("as\uFFFDdf\uFFFDa");

        assertThat(checkSum2).isEqualTo(checkSum1);
        assertThat(checkSum1).isEqualTo(checkSum2);
    }

    @Test
    public void compute_Stream() {
        String valueToHash = "asdf";
        CheckSum checkSum = CheckSum.compute(new ByteArrayInputStream(valueToHash.getBytes()), false);
        assertEquals(ChecksumVersion.latest().getVersion(), checkSum.getVersion());
        assertThat(checkSum.toString()).isNotEqualTo(valueToHash);
        assertEquals(CheckSum.compute(valueToHash).toString(), checkSum.toString());
    }

    @Test
    public void toString_test() {
        assertThat(CheckSum.parse("9:asdf")).hasToString("9:asdf");
    }

    @Test
    @SuppressWarnings("AssertBetweenInconvertibleTypes")
    public void equals() {
        assertThat(CheckSum.parse("9:asdf")).isEqualTo(CheckSum.parse("9:asdf"));

        assertThat(CheckSum.parse("8:asdf")).isNotEqualTo(CheckSum.parse("9:asdf"));
        assertThat(CheckSum.parse("9:qwert")).isNotEqualTo(CheckSum.parse("9:asdf"));
        assertThat(CheckSum.parse("9:asdf")).isNotEqualTo(12);
        assertThat(CheckSum.parse("9:asdf")).isNotEqualTo(null);
    }

    @Test
    public void equals_toItself() {
        CheckSum checkSum = CheckSum.parse("9:asdf");
        assertThat(checkSum).isEqualTo(checkSum);
    }

    @Test
    public void hashCode_test() {
        assertThat(CheckSum.parse(":")).hasSameHashCodeAs(CheckSum.parse(":"));
        assertThat(CheckSum.parse("9:foo")).hasSameHashCodeAs(CheckSum.parse("9:foo"));
        assertThat(CheckSum.parse("9:foo")).doesNotHaveSameHashCodeAs(CheckSum.parse("9:bar"));
        assertThat(CheckSum.parse("9:foo")).doesNotHaveSameHashCodeAs(CheckSum.parse("8:foo"));
    }

    @Test
    public void compute_lineEndingsDontMatter() {
        String checkSum = CheckSum.compute("a string\nwith\nlines").toString();
        assertEquals(checkSum, CheckSum.compute("a string\rwith\rlines").toString());
        assertEquals(checkSum, CheckSum.compute("a string\r\nwith\r\nlines").toString());
        assertEquals(checkSum, CheckSum.compute("a string\rwith\nlines").toString());

        assertThat(CheckSum.compute("a string\n\nwith\n\nlines").toString()).isNotEqualTo(checkSum);

        assertThat(CheckSum.compute(new ByteArrayInputStream("a string\nwith\nlines".getBytes()), true)).hasToString(checkSum);
        assertThat(CheckSum.compute(new ByteArrayInputStream("a string\rwith\rlines".getBytes()), true)).hasToString(checkSum);
        assertThat(CheckSum.compute(new ByteArrayInputStream("a string\r\nwith\r\nlines".getBytes()), true)).hasToString(checkSum);
        assertThat(CheckSum.compute(new ByteArrayInputStream("a string\rwith\r\nlines".getBytes()), true)).hasToString(checkSum);
    }

    @Test
    public void compute_lineEndingsDontMatter_multiline() {
        String checkSum = CheckSum.compute("a string\n\nwith\n\nlines").toString();
        assertThat(CheckSum.compute("a string\r\rwith\r\rlines")).hasToString(checkSum);
        assertThat(CheckSum.compute("a string\r\n\r\nwith\r\n\r\nlines")).hasToString(checkSum);
        assertThat(CheckSum.compute(new ByteArrayInputStream("a string\n\nwith\n\nlines".getBytes()), true)).hasToString(checkSum);
        assertThat(CheckSum.compute(new ByteArrayInputStream("a string\r\rwith\r\rlines".getBytes()), true)).hasToString(checkSum);
        assertThat(CheckSum.compute(new ByteArrayInputStream("a string\r\n\r\nwith\r\n\r\nlines".getBytes()), true)).hasToString(checkSum);
    }
}
