package liquibase.datatype;

import liquibase.database.Database;
import liquibase.database.core.H2Database;
import liquibase.database.core.MSSQLDatabase;
import liquibase.database.core.MySQLDatabase;
import liquibase.database.core.OracleDatabase;
import liquibase.database.core.PostgresDatabase;
import liquibase.datatype.core.BlobType;
import liquibase.datatype.core.BooleanType;
import liquibase.datatype.core.CharType;
import liquibase.datatype.core.ClobType;
import liquibase.datatype.core.DateTimeType;
import liquibase.datatype.core.DecimalType;
import liquibase.datatype.core.IntType;
import liquibase.datatype.core.TimeType;
import liquibase.datatype.core.UUIDType;
import liquibase.datatype.core.XMLType;
import liquibase.datatype.core.TimestampType;
import liquibase.datatype.core.VarcharType;
import lombok.val;
import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class DataTypeDirectRequirementsTest {

    @Test
    public void varcharBuildsDialectType() {
        VarcharType type = new VarcharType();
        val h2 = new H2Database();
        assertNotNull(type.toDatabaseDataType(h2));
        assertTrue(type.toDatabaseDataType(h2).toString().toUpperCase().contains("VARCHAR"));
        assertNotNull(type.getLoadTypeName());
    }

    @Test
    public void booleanBuildsDialectLiterals() {
        BooleanType type = new BooleanType();
        assertNotNull(type.objectToSql(true, new MySQLDatabase()));
        assertNotNull(type.objectToSql(false, new PostgresDatabase()));
        assertNotNull(type.toDatabaseDataType(new H2Database()));
    }

    @Test
    public void timestampAndBlobBuildDialectTypes() {
        TimestampType timestamp = new TimestampType();
        BlobType blob = new BlobType();
        val h2 = new H2Database();
        assertNotNull(timestamp.toDatabaseDataType(h2));
        assertNotNull(blob.toDatabaseDataType(h2));
        assertNotNull(timestamp.getLoadTypeName());
        assertNotNull(blob.getLoadTypeName());
    }

    @Test
    public void clobCharDecimalBuildDialectTypes() {
        val h2 = new H2Database();
        assertNotNull(new ClobType().toDatabaseDataType(h2));
        assertNotNull(new CharType().toDatabaseDataType(h2));
        assertNotNull(new DecimalType().toDatabaseDataType(new OracleDatabase()));
        assertNotNull(new DecimalType().toDatabaseDataType(new MSSQLDatabase()));
    }

    @Test
    public void temporalAndIdentifierTypesBuildDialectTypes() {
        val h2 = new H2Database();
        assertNotNull(new DateTimeType().toDatabaseDataType(h2));
        assertNotNull(new TimeType().toDatabaseDataType(h2));
        assertNotNull(new XMLType().toDatabaseDataType(h2));
        assertNotNull(new UUIDType().toDatabaseDataType(h2));
        assertNotNull(new IntType().toDatabaseDataType(h2));
        assertNotNull(new IntType().objectToSql(7, h2));
    }

    @Test
    public void temporalAndLobTypesRenderValues() {
        val h2 = new H2Database();
        val timestamp = new java.sql.Timestamp(0L);
        assertNotNull(new DateTimeType().objectToSql(timestamp, h2));
        assertNotNull(new TimestampType().objectToSql(timestamp, h2));
        assertNotNull(new TimeType().objectToSql(new java.sql.Time(0L), h2));
        assertNotNull(new BlobType().objectToSql(new byte[]{1, 2}, h2));
        assertNotNull(new ClobType().objectToSql("text", h2));
        assertNotNull(new BooleanType().objectToSql(true, h2));
        assertNotNull(new CharType().objectToSql("x", h2));
    }

    @Test
    public void typedDatabaseIsNotNull() {
        Database database = new H2Database();
        assertNotNull(database);
    }
}
