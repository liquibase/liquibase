package liquibase.datatype;

import liquibase.database.core.H2Database;
import liquibase.datatype.core.IntType;
import org.junit.Test;

import static org.junit.Assert.assertNotNull;

public class IntTypeDirectTest {
    @Test
    public void directIntTypeConversion() {
        IntType type = new IntType();
        assertNotNull(type.toDatabaseDataType(new H2Database()));
        assertNotNull(type.objectToSql(42, new H2Database()));
        assertNotNull(type.getLoadTypeName());
    }
}
