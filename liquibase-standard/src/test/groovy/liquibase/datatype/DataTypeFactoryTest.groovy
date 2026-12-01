package liquibase.datatype

import liquibase.database.core.*
import liquibase.datatype.core.*
import liquibase.exception.UnexpectedLiquibaseException
import spock.lang.Specification
import spock.lang.Unroll

class DataTypeFactoryTest extends Specification {

    @Unroll("#featureName: #liquibaseString for #database")
    void fromDescription() throws Exception {
        when:
        def liquibaseType = DataTypeFactory.getInstance().fromDescription(liquibaseString, database)
        def databaseType = liquibaseType.toDatabaseDataType(database)
        def autoIncrement = liquibaseType.metaClass.respondsTo(liquibaseType, "isAutoIncrement") && liquibaseType.isAutoIncrement()

        then:
        databaseString == databaseType.toString()
        expectedType == liquibaseType.getClass()
        expectedAutoIncrement == autoIncrement

        where:
        liquibaseString                                | database               | databaseString                                 | expectedType  | expectedAutoIncrement
        "int"                                          | new MockDatabase()     | "INT"                                          | IntType       | false
        "varchar(255)"                                 | new MockDatabase()     | "VARCHAR(255)"                                 | VarcharType   | false
        " varchar(255) "                               | new MockDatabase()     | "VARCHAR(255)"                                 | VarcharType   | false
        "int{autoIncrement:true}"                      | new MockDatabase()     | "INT"                                          | IntType       | true
        "int{autoIncrement:false}"                     | new MockDatabase()     | "INT"                                          | IntType       | false
        "int{}"                                        | new MockDatabase()     | "INT"                                          | IntType       | false
        "character varying(256)"                       | new MockDatabase()     | "VARCHAR(256)"                                 | VarcharType   | false
        "serial8"                                      | new MockDatabase()     | "BIGINT"                                       | BigIntType    | true
        "int4"                                         | new MockDatabase()     | "INT"                                          | IntType       | false
        "serial4"                                      | new MockDatabase()     | "INT"                                          | IntType       | true
        "xml"                                          | new MockDatabase()     | "XML"                                          | XMLType       | false
        "real"                                         | new DB2Database()      | "REAL"                                         | FloatType     | false
        "varbinary(200)"                               | new DB2Database()      | "VARBINARY(200)"                               | BlobType      | false
        "binary(200)"                                  | new DB2Database()      | "BINARY(200)"                                  | BlobType      | false
        "java.sql.Types.VARBINARY(200)"                | new DB2Database()      | "VARBINARY(200)"                               | BlobType      | false
        "xml"                                          | new DB2Database()      | "XML"                                          | XMLType       | false
        "bigint"                                       | new MSSQLDatabase()    | "bigint"                                       | BigIntType    | false
        "[bigint]"                                     | new MSSQLDatabase()    | "bigint"                                       | BigIntType    | false
        "binary"                                       | new MSSQLDatabase()    | "binary(1)"                                    | BlobType      | false
        "[binary]"                                     | new MSSQLDatabase()    | "binary(1)"                                    | BlobType      | false
        "binary(8000)"                                 | new MSSQLDatabase()    | "binary(8000)"                                 | BlobType      | false
        "[binary](8000)"                               | new MSSQLDatabase()    | "binary(8000)"                                 | BlobType      | false
        "bit"                                          | new MSSQLDatabase()    | "bit"                                          | BooleanType   | false
        "[bit]"                                        | new MSSQLDatabase()    | "bit"                                          | BooleanType   | false
        "blob"                                         | new MSSQLDatabase()    | "varbinary(MAX)"                               | BlobType      | false
        "boolean"                                      | new MSSQLDatabase()    | "bit"                                          | BooleanType   | false
        "char"                                         | new MSSQLDatabase()    | "char(1)"                                      | CharType      | false
        "[char]"                                       | new MSSQLDatabase()    | "char(1)"                                      | CharType      | false
        "char(8000)"                                   | new MSSQLDatabase()    | "char(8000)"                                   | CharType      | false
        "[char](8000)"                                 | new MSSQLDatabase()    | "char(8000)"                                   | CharType      | false
        "clob"                                         | new MSSQLDatabase()    | "varchar(MAX)"                                 | ClobType      | false
        "currency"                                     | new MSSQLDatabase()    | "money"                                        | CurrencyType  | false
        "date"                                         | new MSSQLDatabase()    | "date"                                         | DateType      | false
        "[date]"                                       | new MSSQLDatabase()    | "date"                                         | DateType      | false
        "datetime"                                     | new MSSQLDatabase()    | "datetime"                                     | DateTimeType  | false
        "[datetime]"                                   | new MSSQLDatabase()    | "datetime"                                     | DateTimeType  | false
        "datetime2"                                    | new MSSQLDatabase()    | "datetime2"                                    | DateTimeType  | false
        "[datetime2]"                                  | new MSSQLDatabase()    | "datetime2"                                    | DateTimeType  | false
        "datetime2(6)"                                 | new MSSQLDatabase()    | "datetime2(6)"                                 | DateTimeType  | false
        "[datetime2](6)"                               | new MSSQLDatabase()    | "datetime2(6)"                                 | DateTimeType  | false
        "datetime2(7)"                                 | new MSSQLDatabase()    | "datetime2"                                    | DateTimeType  | false
        "[datetime2](7)"                               | new MSSQLDatabase()    | "datetime2"                                    | DateTimeType  | false
        "datetimeoffset"                               | new MSSQLDatabase()    | "datetimeoffset"                               | UnknownType   | false
        "[datetimeoffset]"                             | new MSSQLDatabase()    | "datetimeoffset"                               | UnknownType   | false
        "datetimeoffset(6)"                            | new MSSQLDatabase()    | "datetimeoffset(6)"                            | UnknownType   | false
        "[datetimeoffset](6)"                          | new MSSQLDatabase()    | "datetimeoffset(6)"                            | UnknownType   | false
        "datetimeoffset(7)"                            | new MSSQLDatabase()    | "datetimeoffset"                               | UnknownType   | false
        "[datetimeoffset](7)"                          | new MSSQLDatabase()    | "datetimeoffset"                               | UnknownType   | false
        "decimal"                                      | new MSSQLDatabase()    | "decimal(18, 0)"                               | DecimalType   | false
        "[decimal]"                                    | new MSSQLDatabase()    | "decimal(18, 0)"                               | DecimalType   | false
        "decimal(19)"                                  | new MSSQLDatabase()    | "decimal(19, 0)"                               | DecimalType   | false
        "[decimal](19)"                                | new MSSQLDatabase()    | "decimal(19, 0)"                               | DecimalType   | false
        "decimal(19, 2)"                               | new MSSQLDatabase()    | "decimal(19, 2)"                               | DecimalType   | false
        "[decimal](19, 2)"                             | new MSSQLDatabase()    | "decimal(19, 2)"                               | DecimalType   | false
        "double"                                       | new MSSQLDatabase()    | "float(53)"                                    | DoubleType    | false
        "float"                                        | new MSSQLDatabase()    | "float(53)"                                    | FloatType     | false
        "[float]"                                      | new MSSQLDatabase()    | "float(53)"                                    | FloatType     | false
        "float(53)"                                    | new MSSQLDatabase()    | "float(53)"                                    | FloatType     | false
        "[float](53)"                                  | new MSSQLDatabase()    | "float(53)"                                    | FloatType     | false
        "geography"                                    | new MSSQLDatabase()    | "geography"                                    | UnknownType   | false
        "[geography]"                                  | new MSSQLDatabase()    | "geography"                                    | UnknownType   | false
        "geography(1, 2)"                              | new MSSQLDatabase()    | "geography"                                    | UnknownType   | false
        "geometry"                                     | new MSSQLDatabase()    | "geometry"                                     | UnknownType   | false
        "[geometry]"                                   | new MSSQLDatabase()    | "geometry"                                     | UnknownType   | false
        "geometry(3, 4)"                               | new MSSQLDatabase()    | "geometry"                                     | UnknownType   | false
        "image"                                        | new MSSQLDatabase()    | "image"                                        | BlobType      | false
        "[image]"                                      | new MSSQLDatabase()    | "image"                                        | BlobType      | false
        "int"                                          | new MSSQLDatabase()    | "int"                                          | IntType       | false
        "[int]"                                        | new MSSQLDatabase()    | "int"                                          | IntType       | false
        "integer"                                      | new MSSQLDatabase()    | "int"                                          | IntType       | false
        "mediumint"                                    | new MSSQLDatabase()    | "int"                                          | MediumIntType | false
        "money"                                        | new MSSQLDatabase()    | "money"                                        | CurrencyType  | false
        "[money]"                                      | new MSSQLDatabase()    | "money"                                        | CurrencyType  | false
        "nchar"                                        | new MSSQLDatabase()    | "nchar(1)"                                     | NCharType     | false
        "[nchar]"                                      | new MSSQLDatabase()    | "nchar(1)"                                     | NCharType     | false
        "nchar(4000)"                                  | new MSSQLDatabase()    | "nchar(4000)"                                  | NCharType     | false
        "[nchar](4000)"                                | new MSSQLDatabase()    | "nchar(4000)"                                  | NCharType     | false
        "nclob"                                        | new MSSQLDatabase()    | "nvarchar(MAX)"                                | ClobType      | false
        "ntext"                                        | new MSSQLDatabase()    | "nvarchar (max)"                               | ClobType      | false
        "[ntext]"                                      | new MSSQLDatabase()    | "nvarchar (max)"                               | ClobType      | false
        "number"                                       | new MSSQLDatabase()    | "numeric(18, 0)"                               | NumberType    | false
        "numeric"                                      | new MSSQLDatabase()    | "numeric(18, 0)"                               | NumberType    | false
        "[numeric]"                                    | new MSSQLDatabase()    | "numeric(18, 0)"                               | NumberType    | false
        "numeric(19)"                                  | new MSSQLDatabase()    | "numeric(19, 0)"                               | NumberType    | false
        "[numeric](19)"                                | new MSSQLDatabase()    | "numeric(19, 0)"                               | NumberType    | false
        "numeric(19, 2)"                               | new MSSQLDatabase()    | "numeric(19, 2)"                               | NumberType    | false
        "[numeric](19, 2)"                             | new MSSQLDatabase()    | "numeric(19, 2)"                               | NumberType    | false
        "nvarchar"                                     | new MSSQLDatabase()    | "nvarchar(1)"                                  | NVarcharType  | false
        "[nvarchar]"                                   | new MSSQLDatabase()    | "nvarchar(1)"                                  | NVarcharType  | false
        "nvarchar(4000)"                               | new MSSQLDatabase()    | "nvarchar(4000)"                               | NVarcharType  | false
        "[nvarchar](4000)"                             | new MSSQLDatabase()    | "nvarchar(4000)"                               | NVarcharType  | false
        "nvarchar(MAX)"                                | new MSSQLDatabase()    | "nvarchar(MAX)"                                | NVarcharType  | false
        "[nvarchar](MAX)"                              | new MSSQLDatabase()    | "nvarchar(MAX)"                                | NVarcharType  | false
        "real"                                         | new MSSQLDatabase()    | "real"                                         | FloatType     | false
        "[real]"                                       | new MSSQLDatabase()    | "real"                                         | FloatType     | false
        "smalldatetime"                                | new MSSQLDatabase()    | "smalldatetime"                                | DateTimeType  | false
        "[smalldatetime]"                              | new MSSQLDatabase()    | "smalldatetime"                                | DateTimeType  | false
        "smallint"                                     | new MSSQLDatabase()    | "smallint"                                     | SmallIntType  | false
        "[smallint]"                                   | new MSSQLDatabase()    | "smallint"                                     | SmallIntType  | false
        "smallmoney"                                   | new MSSQLDatabase()    | "smallmoney"                                   | CurrencyType  | false
        "[smallmoney]"                                 | new MSSQLDatabase()    | "smallmoney"                                   | CurrencyType  | false
        "sql_variant"                                  | new MSSQLDatabase()    | "sql_variant"                                  | UnknownType   | false
        "[sql_variant]"                                | new MSSQLDatabase()    | "sql_variant"                                  | UnknownType   | false
        "sql_variant(5, 6)"                            | new MSSQLDatabase()    | "sql_variant"                                  | UnknownType   | false
        "text"                                         | new MSSQLDatabase()    | "varchar (max)"                                | ClobType      | false
        "[text]"                                       | new MSSQLDatabase()    | "varchar (max)"                                | ClobType      | false
        "time"                                         | new MSSQLDatabase()    | "time"                                         | TimeType      | false
        "[time]"                                       | new MSSQLDatabase()    | "time"                                         | TimeType      | false
        "time(6)"                                      | new MSSQLDatabase()    | "time(6)"                                      | TimeType      | false
        "[time](6)"                                    | new MSSQLDatabase()    | "time(6)"                                      | TimeType      | false
        "time(7)"                                      | new MSSQLDatabase()    | "time"                                         | TimeType      | false
        "[time](7)"                                    | new MSSQLDatabase()    | "time"                                         | TimeType      | false
        "timestamp"                                    | new MSSQLDatabase()    | "datetime2"                                    | TimestampType | false
        "tinyint"                                      | new MSSQLDatabase()    | "tinyint"                                      | TinyIntType   | false
        "[tinyint]"                                    | new MSSQLDatabase()    | "tinyint"                                      | TinyIntType   | false
        "uniqueidentifier"                             | new MSSQLDatabase()    | "uniqueidentifier"                             | UUIDType      | false
        "[uniqueidentifier]"                           | new MSSQLDatabase()    | "uniqueidentifier"                             | UUIDType      | false
        "uuid"                                         | new MSSQLDatabase()    | "uniqueidentifier"                             | UUIDType      | false
        "varbinary"                                    | new MSSQLDatabase()    | "varbinary(1)"                                 | BlobType      | false
        "[varbinary]"                                  | new MSSQLDatabase()    | "varbinary(1)"                                 | BlobType      | false
        "varbinary(8000)"                              | new MSSQLDatabase()    | "varbinary(8000)"                              | BlobType      | false
        "[varbinary](8000)"                            | new MSSQLDatabase()    | "varbinary(8000)"                              | BlobType      | false
        "varbinary(MAX)"                               | new MSSQLDatabase()    | "varbinary(MAX)"                               | BlobType      | false
        "[varbinary](MAX)"                             | new MSSQLDatabase()    | "varbinary(MAX)"                               | BlobType      | false
        "varchar"                                      | new MSSQLDatabase()    | "varchar(1)"                                   | VarcharType   | false
        "[varchar]"                                    | new MSSQLDatabase()    | "varchar(1)"                                   | VarcharType   | false
        "varchar(8000)"                                | new MSSQLDatabase()    | "varchar(8000)"                                | VarcharType   | false
        "[varchar](8000)"                              | new MSSQLDatabase()    | "varchar(8000)"                                | VarcharType   | false
        "varchar(MAX)"                                 | new MSSQLDatabase()    | "varchar(MAX)"                                 | VarcharType   | false
        "[varchar](MAX)"                               | new MSSQLDatabase()    | "varchar(MAX)"                                 | VarcharType   | false
        "xml"                                          | new MSSQLDatabase()    | "xml"                                          | XMLType       | false
        "[xml]"                                        | new MSSQLDatabase()    | "xml"                                          | XMLType       | false
        "xml(CONTENT)"                                 | new MSSQLDatabase()    | "xml(CONTENT)"                                 | XMLType       | false
        "[xml](CONTENT)"                               | new MSSQLDatabase()    | "xml(CONTENT)"                                 | XMLType       | false
        "xml(DOCUMENT)"                                | new MSSQLDatabase()    | "xml(DOCUMENT)"                                | XMLType       | false
        "[xml](DOCUMENT)"                              | new MSSQLDatabase()    | "xml(DOCUMENT)"                                | XMLType       | false
        "xml(MySchema.MyXmlSchemaCollection)"          | new MSSQLDatabase()    | "xml(MySchema.MyXmlSchemaCollection)"          | XMLType       | false
        "xml(MySchema.MyXmlSchemaCollection)"          | new MSSQLDatabase()    | "xml(MySchema.MyXmlSchemaCollection)"          | XMLType       | false
        "xml(CONTENT MySchema.MyXmlSchemaCollection)"  | new MSSQLDatabase()    | "xml(CONTENT MySchema.MyXmlSchemaCollection)"  | XMLType       | false
        "xml(CONTENT MySchema.MyXmlSchemaCollection)"  | new MSSQLDatabase()    | "xml(CONTENT MySchema.MyXmlSchemaCollection)"  | XMLType       | false
        "xml(DOCUMENT MySchema.MyXmlSchemaCollection)" | new MSSQLDatabase()    | "xml(DOCUMENT MySchema.MyXmlSchemaCollection)" | XMLType       | false
        "xml(DOCUMENT MySchema.MyXmlSchemaCollection)" | new MSSQLDatabase()    | "xml(DOCUMENT MySchema.MyXmlSchemaCollection)" | XMLType       | false
        "MySchema.MyUDT"                               | new MSSQLDatabase()    | "MySchema.MyUDT"                               | UnknownType   | false
        "MySchema.[MyUDT]"                             | new MSSQLDatabase()    | "MySchema.[MyUDT]"                             | UnknownType   | false
        "[MySchema].MyUDT"                             | new MSSQLDatabase()    | "MySchema.MyUDT"                               | UnknownType   | false
        "[MySchema].[MyUDT]"                           | new MSSQLDatabase()    | "[MySchema].[MyUDT]"                           | UnknownType   | false
        "char COLLATE Latin1_General_BIN"              | new MSSQLDatabase()    | "char(1) COLLATE Latin1_General_BIN"           | CharType      | false
        "[char] COLLATE Latin1_General_BIN"            | new MSSQLDatabase()    | "char(1) COLLATE Latin1_General_BIN"           | CharType      | false
        "char(255) COLLATE Latin1_General_BIN"         | new MSSQLDatabase()    | "char(255) COLLATE Latin1_General_BIN"         | CharType      | false
        "[char](255) COLLATE Latin1_General_BIN"       | new MSSQLDatabase()    | "char(255) COLLATE Latin1_General_BIN"         | CharType      | false
        "nchar COLLATE Latin1_General_BIN"             | new MSSQLDatabase()    | "nchar(1) COLLATE Latin1_General_BIN"          | NCharType     | false
        "[nchar] COLLATE Latin1_General_BIN"           | new MSSQLDatabase()    | "nchar(1) COLLATE Latin1_General_BIN"          | NCharType     | false
        "nchar(255) COLLATE Latin1_General_BIN"        | new MSSQLDatabase()    | "nchar(255) COLLATE Latin1_General_BIN"        | NCharType     | false
        "[nchar](255) COLLATE Latin1_General_BIN"      | new MSSQLDatabase()    | "nchar(255) COLLATE Latin1_General_BIN"        | NCharType     | false
        "ntext COLLATE Latin1_General_BIN"             | new MSSQLDatabase()    | "nvarchar (max) COLLATE Latin1_General_BIN"    | ClobType      | false
        "[ntext] COLLATE Latin1_General_BIN"           | new MSSQLDatabase()    | "nvarchar (max) COLLATE Latin1_General_BIN"    | ClobType      | false
        "nvarchar COLLATE Latin1_General_BIN"          | new MSSQLDatabase()    | "nvarchar(1) COLLATE Latin1_General_BIN"       | NVarcharType  | false
        "[nvarchar] COLLATE Latin1_General_BIN"        | new MSSQLDatabase()    | "nvarchar(1) COLLATE Latin1_General_BIN"       | NVarcharType  | false
        "nvarchar(255) COLLATE Latin1_General_BIN"     | new MSSQLDatabase()    | "nvarchar(255) COLLATE Latin1_General_BIN"     | NVarcharType  | false
        "[nvarchar](255) COLLATE Latin1_General_BIN"   | new MSSQLDatabase()    | "nvarchar(255) COLLATE Latin1_General_BIN"     | NVarcharType  | false
        "nvarchar(MAX) COLLATE Latin1_General_BIN"     | new MSSQLDatabase()    | "nvarchar(MAX) COLLATE Latin1_General_BIN"     | NVarcharType  | false
        "[nvarchar](MAX) COLLATE Latin1_General_BIN"   | new MSSQLDatabase()    | "nvarchar(MAX) COLLATE Latin1_General_BIN"     | NVarcharType  | false
        "text COLLATE Latin1_General_BIN"              | new MSSQLDatabase()    | "varchar (max) COLLATE Latin1_General_BIN"     | ClobType      | false
        "[text] COLLATE Latin1_General_BIN"            | new MSSQLDatabase()    | "varchar (max) COLLATE Latin1_General_BIN"     | ClobType      | false
        "varchar COLLATE Latin1_General_BIN"           | new MSSQLDatabase()    | "varchar(1) COLLATE Latin1_General_BIN"        | VarcharType   | false
        "[varchar] COLLATE Latin1_General_BIN"         | new MSSQLDatabase()    | "varchar(1) COLLATE Latin1_General_BIN"        | VarcharType   | false
        "varchar(255) COLLATE Latin1_General_BIN"      | new MSSQLDatabase()    | "varchar(255) COLLATE Latin1_General_BIN"      | VarcharType   | false
        "[varchar](255) COLLATE Latin1_General_BIN"    | new MSSQLDatabase()    | "varchar(255) COLLATE Latin1_General_BIN"      | VarcharType   | false
        "varchar(MAX) COLLATE Latin1_General_BIN"      | new MSSQLDatabase()    | "varchar(MAX) COLLATE Latin1_General_BIN"      | VarcharType   | false
        "[varchar](MAX) COLLATE Latin1_General_BIN"    | new MSSQLDatabase()    | "varchar(MAX) COLLATE Latin1_General_BIN"      | VarcharType   | false
        "VARCHAR(20 CHAR)"                             | new MSSQLDatabase()    | "varchar(20)"                                  | VarcharType   | false
        "varchar(20 char)"                             | new MSSQLDatabase()    | "varchar(20)"                                  | VarcharType   | false
        "CHAR(20 CHAR)"                                | new MSSQLDatabase()    | "char(20)"                                     | CharType      | false
        "INT"                                          | new MySQLDatabase()    | "INT"                                          | IntType       | false
        "INT UNSIGNED"                                 | new MySQLDatabase()    | "INT UNSIGNED"                                 | IntType       | false
        "INT(11) UNSIGNED"                             | new MySQLDatabase()    | "INT UNSIGNED"                                 | IntType       | false
        "TINYINT"                                      | new MySQLDatabase()    | "TINYINT"                                      | TinyIntType   | false
        "TINYINT UNSIGNED"                             | new MySQLDatabase()    | "TINYINT UNSIGNED"                             | TinyIntType   | false
        "TINYINT(1) UNSIGNED"                          | new MySQLDatabase()    | "TINYINT(1) UNSIGNED"                          | TinyIntType   | false
        // boolean / bit(1) on MySQL must canonicalise to TINYINT(1); bit(n>1) stays as BIT(n)
        "boolean"                                      | new MySQLDatabase()    | "TINYINT(1)"                                   | BooleanType   | false
        "bit(1)"                                       | new MySQLDatabase()    | "TINYINT(1)"                                   | BooleanType   | false
        "bit(8)"                                       | new MySQLDatabase()    | "BIT(8)"                                       | BooleanType   | false
        "SMALLINT"                                     | new MySQLDatabase()    | "SMALLINT"                                     | SmallIntType  | false
        "SMALLINT UNSIGNED"                            | new MySQLDatabase()    | "SMALLINT UNSIGNED"                            | SmallIntType  | false
        "MEDIUMINT"                                    | new MySQLDatabase()    | "MEDIUMINT"                                    | MediumIntType | false
        "MEDIUMINT UNSIGNED"                           | new MySQLDatabase()    | "MEDIUMINT UNSIGNED"                           | MediumIntType | false
        "BIGINT"                                       | new MySQLDatabase()    | "BIGINT"                                       | BigIntType    | false
        "BIGINT UNSIGNED"                              | new MySQLDatabase()    | "BIGINT UNSIGNED"                              | BigIntType    | false
        "BINARY(16)"                                   | new MySQLDatabase()    | "BINARY(16)"                                   | BlobType      | false
        "tinyblob"                                     | new MySQLDatabase()    | "TINYBLOB"                                     | BlobType      | false
        "tinytext"                                     | new MySQLDatabase()    | "TINYTEXT"                                     | ClobType      | false
        "mediumblob"                                   | new MySQLDatabase()    | "MEDIUMBLOB"                                   | BlobType      | false
        "mediumtext"                                   | new MySQLDatabase()    | "MEDIUMTEXT"                                   | ClobType      | false
        "real"                                         | new MySQLDatabase()    | "REAL"                                         | FloatType     | false
        "timestamptz"                                  | new MySQLDatabase()    | "timestamp"                                    | TimestampType | false
        "timestamp with time zone"                      | new MySQLDatabase()   | "timestamp"                                    | TimestampType | false
        "timestamp with timezone"                      | new MySQLDatabase()    | "timestamp"                                    | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE"       | new MySQLDatabase()    | "timestamp"                                    | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE(6)"    | new MySQLDatabase()    | "timestamp(6)"                                 | TimestampType | false
        "timestamp"                                    | new MySQLDatabase()    | "timestamp"                                    | TimestampType | false
        "timestamp(3)"                                 | new MySQLDatabase()    | "timestamp(3)"                                 | TimestampType | false
        "TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" | new MySQLDatabase() | "TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" | TimestampType | false
        "TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" | new MariaDBDatabase() | "TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" | TimestampType | false
        "timestamp(3) not null default current_timestamp(3) on update current_timestamp(3)" | new MySQLDatabase() | "timestamp(3) not null default current_timestamp(3) on update current_timestamp(3)" | TimestampType | false
        "TIMESTAMPTZ"                                  | new MySQLDatabase()    | "timestamp"                                    | TimestampType | false
        "timestamptz(3)"                               | new MySQLDatabase()    | "timestamp(3)"                                 | TimestampType | false
        "java.sql.Types.TIMESTAMP"                     | new MySQLDatabase()    | "timestamp"                                    | TimestampType | false
        "java.sql.Types.TIMESTAMP(3)"                  | new MySQLDatabase()    | "timestamp(3)"                                 | TimestampType | false
        "java.sql.Timestamp"                           | new MySQLDatabase()    | "timestamp"                                    | TimestampType | false
        "java.sql.Timestamp(6)"                        | new MySQLDatabase()    | "timestamp(6)"                                 | TimestampType | false
        "nclob"                                        | new OracleDatabase()   | "NCLOB"                                        | ClobType      | false
        "xml"                                          | new OracleDatabase()   | "XMLTYPE"                                      | XMLType       | false
        "xmltype"                                      | new OracleDatabase()   | "XMLTYPE"                                      | XMLType       | false
        "timestamp"                                    | new OracleDatabase()   | "TIMESTAMP"                                    | TimestampType | false
        "timestamp(6)"                                 | new OracleDatabase()   | "TIMESTAMP(6)"                                 | TimestampType | false
        "TIMESTAMP WITH TIMEZONE"                      | new OracleDatabase()   | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "TIMESTAMP(6) WITH TIMEZONE"                   | new OracleDatabase()   | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "TIMESTAMP WITH TIME ZONE"                     | new OracleDatabase()   | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "TIMESTAMP(6) WITH TIME ZONE"                  | new OracleDatabase()   | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "TIMESTAMP(6) WITH TIME ZONE(13)"              | new OracleDatabase()   | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "timestamp without timezone"                   | new OracleDatabase()   | "TIMESTAMP"                                    | TimestampType | false
        "timestamp(6) without timezone"                | new OracleDatabase()   | "TIMESTAMP(6)"                                 | TimestampType | false
        "timestamptz"                                  | new OracleDatabase()   | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "timestamptz(6)"                               | new OracleDatabase()   | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "java.sql.Timestamp"                           | new OracleDatabase()   | "TIMESTAMP"                                    | TimestampType | false
        "java.sql.Timestamp(6)"                        | new OracleDatabase()   | "TIMESTAMP(6)"                                 | TimestampType | false
        "java.sql.Types.TIMESTAMP"                     | new OracleDatabase()   | "TIMESTAMP"                                    | TimestampType | false
        "java.sql.Types.TIMESTAMP(6)"                  | new OracleDatabase()   | "TIMESTAMP(6)"                                 | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE"       | new OracleDatabase()   | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE(6)"    | new OracleDatabase()   | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "xml"                                          | new PostgresDatabase() | "XML"                                          | XMLType       | false
        "timestamp"                                    | new PostgresDatabase() | "TIMESTAMP WITHOUT TIME ZONE"                  | TimestampType | false
        "timestamp(6)"                                 | new PostgresDatabase() | "TIMESTAMP(6) WITHOUT TIME ZONE"               | TimestampType | false
        "timestamp with timezone"                      | new PostgresDatabase() | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "timestamp(6) with timezone"                   | new PostgresDatabase() | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "timestamp without timezone"                   | new PostgresDatabase() | "TIMESTAMP WITHOUT TIME ZONE"                  | TimestampType | false
        "timestamp(6) without timezone"                | new PostgresDatabase() | "TIMESTAMP(6) WITHOUT TIME ZONE"               | TimestampType | false
        "timestamptz"                                  | new PostgresDatabase() | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "timestamptz(6)"                               | new PostgresDatabase() | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "java.sql.Timestamp"                           | new PostgresDatabase() | "TIMESTAMP WITHOUT TIME ZONE"                  | TimestampType | false
        "java.sql.Timestamp(6)"                        | new PostgresDatabase() | "TIMESTAMP(6) WITHOUT TIME ZONE"               | TimestampType | false
        "java.sql.Types.TIMESTAMP"                     | new PostgresDatabase() | "TIMESTAMP WITHOUT TIME ZONE"                  | TimestampType | false
        "java.sql.Types.TIMESTAMP(6)"                  | new PostgresDatabase() | "TIMESTAMP(6) WITHOUT TIME ZONE"               | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE"       | new PostgresDatabase() | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE(6)"    | new PostgresDatabase() | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "BINARY(16)"                                   | new H2Database()       | "BINARY(16)"                                   | BlobType      | false
        "timestamp"                                    | new H2Database()       | "TIMESTAMP"                                    | TimestampType | false
        "timestamp(6)"                                 | new H2Database()       | "TIMESTAMP(6)"                                 | TimestampType | false
        "TIMESTAMP WITH TIMEZONE"                      | new H2Database()       | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "TIMESTAMP(6) WITH TIMEZONE"                   | new H2Database()       | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "timestamp without timezone"                   | new H2Database()       | "TIMESTAMP"                                    | TimestampType | false
        "timestamp(6) without timezone"                | new H2Database()       | "TIMESTAMP(6)"                                 | TimestampType | false
        "timestamptz"                                  | new H2Database()       | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "timestamptz(6)"                               | new H2Database()       | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "java.sql.Timestamp"                           | new H2Database()       | "TIMESTAMP"                                    | TimestampType | false
        "java.sql.Timestamp(6)"                        | new H2Database()       | "TIMESTAMP(6)"                                 | TimestampType | false
        "java.sql.Types.TIMESTAMP"                     | new H2Database()       | "TIMESTAMP"                                    | TimestampType | false
        "java.sql.Types.TIMESTAMP(6)"                  | new H2Database()       | "TIMESTAMP(6)"                                 | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE"       | new H2Database()       | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE(6)"    | new H2Database()       | "TIMESTAMP(6) WITH TIME ZONE"                  | TimestampType | false
        "\${invalidParam}"                             | new H2Database()       | "\${INVALIDPARAM}"                             | UnknownType   | false
        "currency"                                     | new H2Database()       | "DECIMAL(18, 4)"                               | CurrencyType  | false
        "BOOLEAN"                                      | new H2Database()       | "BOOLEAN"                                      | BooleanType   | false
        "BOOLEAN(1)"                                   | new H2Database()       | "BOOLEAN"                                      | BooleanType   | false
        "BOOLEAN(0)"                                   | new H2Database()       | "BOOLEAN"                                      | BooleanType   | false
        "BOOLEAN(10)"                                  | new H2Database()       | "BOOLEAN"                                      | BooleanType   | false
        "INT(20)"                                      | new SybaseDatabase()   | "INT"                                          | IntType       | false
        "SMALLINT(20)"                                 | new SybaseDatabase()   | "SMALLINT"                                     | SmallIntType  | false
        "TINYINT(20)"                                  | new SybaseDatabase()   | "TINYINT"                                      | TinyIntType   | false
        "long binary"                                  | new SybaseDatabase()   | "IMAGE"                                        | BlobType      | false
        "long varbinary"                               | new SybaseDatabase()   | "IMAGE"                                        | BlobType      | false
        "long varchar"                                 | new SybaseDatabase()   | "TEXT"                                         | ClobType      | false
        "long nvarchar"                                | new SybaseDatabase()   | "TEXT"                                         | ClobType      | false
        "character varying"                            | new SybaseDatabase()   | "VARCHAR"                                      | VarcharType   | false
        "uuid"                                         | new MariaDBDatabase()  | "UUID"                                         | UUIDType      | false
        "timestamp"                                    | new FirebirdDatabase() | "TIMESTAMP"                                    | TimestampType | false
        "timestamp(6)"                                 | new FirebirdDatabase() | "TIMESTAMP"                                    | TimestampType | false
        "timestamptz"                                  | new FirebirdDatabase() | "TIMESTAMP"                                    | TimestampType | false
        "timestamp"                                    | new DerbyDatabase()    | "TIMESTAMP"                                    | TimestampType | false
        "timestamptz"                                  | new DerbyDatabase()    | "TIMESTAMP"                                    | TimestampType | false
        "timestamp"                                    | new HsqlDatabase()     | "TIMESTAMP"                                    | TimestampType | false
        "timestamptz"                                  | new HsqlDatabase()     | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "TIMESTAMP WITH TIMEZONE"                      | new HsqlDatabase()     | "TIMESTAMP WITH TIME ZONE"                     | TimestampType | false
        "timestamptz"                                  | new InformixDatabase() | "DATETIME YEAR TO FRACTION(5)"                 | TimestampType | false
    }

    @Unroll("#featureName: #liquibaseString for #database")
    void "timestamp with time zone is kept under a Turkish default locale"() {
        given:
        Locale savedDefault = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        when:
        def databaseType = DataTypeFactory.getInstance().fromDescription(liquibaseString, database).toDatabaseDataType(database)

        then:
        databaseType.toString() == databaseString

        cleanup:
        Locale.setDefault(savedDefault)

        where:
        liquibaseString                          | database               | databaseString
        "java.sql.Types.TIMESTAMP_WITH_TIMEZONE" | new PostgresDatabase() | "TIMESTAMP WITH TIME ZONE"
        "TIMESTAMPTZ"                            | new H2Database()       | "TIMESTAMP WITH TIME ZONE"
        "TIMESTAMP WITH TIME ZONE"               | new MySQLDatabase()    | "timestamp"
    }

    @Unroll("#featureName: #object for #database")
    void fromObject() throws Exception {
        when:
        def liquibaseType = DataTypeFactory.getInstance().fromObject(object, database)

        then:
        liquibaseType.objectToSql(object, database) == expectedSql
        liquibaseType.getClass() == expectedType

        where:
        object                       | database           | expectedType | expectedSql
        Integer.valueOf("10000000")  | new MockDatabase() | IntType      | "10000000"
        Long.valueOf("10000000")     | new MockDatabase() | BigIntType   | "10000000"
        new BigInteger("10000000")   | new MockDatabase() | BigIntType   | "10000000"
        Float.valueOf("10000000.0")  | new MockDatabase() | FloatType    | "1.0E7"
        Float.valueOf("10000000.1")  | new MockDatabase() | FloatType    | "1.0E7"
        Double.valueOf("10000000.0") | new MockDatabase() | DoubleType   | "1.0E7"
        Double.valueOf("10000000.1") | new MockDatabase() | DoubleType   | "1.00000001E7"
        new BigDecimal("10000000.0") | new MockDatabase() | DecimalType  | "10000000"
        new BigDecimal("10000000.1") | new MockDatabase() | DecimalType  | "10000000.1"
        "10000000"                   | new MockDatabase() | VarcharType  | "'10000000'"
    }

    def "fromDescription returns null for a null definition"() {
        expect:
        DataTypeFactory.getInstance().fromDescription(null, new MockDatabase()) == null
        DataTypeFactory.getInstance().fromDescription(null, null) == null
    }

    def "fromDescription turns property placeholders into unknown types without parsing them"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription('${column.type}', new MockDatabase())

        then:
        type instanceof UnknownType
        type.name == '${column.type}'
        type.getParameters().length == 0
    }

    @Unroll("#featureName: '#definition' on #database")
    def "fromDescription strips the identity keyword"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription(definition, database)

        then:
        type.class == expectedType
        type instanceof IntType || type instanceof BigIntType ? type.isAutoIncrement() == autoIncrement : !autoIncrement

        where:
        definition        | database           | expectedType  | autoIncrement
        "int identity"    | new MockDatabase() | IntType       | true
        "INT IDENTITY"    | new MockDatabase() | IntType       | true
        "bigint identity" | new MockDatabase() | BigIntType    | true
        "smallint identity" | new MockDatabase() | SmallIntType | false
        "varchar identity"  | new MockDatabase() | VarcharType  | false
    }

    @Unroll("#featureName: '#definition'")
    def "fromDescription unquotes delimited identifier types"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription(definition, new MockDatabase())

        then:
        type instanceof IntType
        type.name == "int"

        where:
        definition << ['"int"', "[int]", "`int`", "'int'"]
    }

    def "fromDescription does not unquote identifiers with more than one closing quote"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription('"int"x"', new MockDatabase())

        then:
        type instanceof UnknownType
        type.name == '"int"x"'
    }

    @Unroll("#featureName: '#definition'")
    def "fromDescription keeps types with a varying/long prefix together"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription(definition, new MockDatabase())

        then:
        type.class == expectedType

        where:
        definition            | expectedType
        "character varying(10)" | VarcharType
        "long varchar"        | ClobType
        "long nvarchar"       | ClobType
        "long binary"         | BlobType
        "long varbinary"      | BlobType
        "bit varying(10)"     | UnknownType
    }

    def "fromDescription keeps INTERVAL definitions as unknown types"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription("INTERVAL DAY TO SECOND", new MockDatabase())

        then:
        type instanceof UnknownType
        type.name == "INTERVAL DAY TO SECOND"
    }

    def "fromDescription records trailing additional information"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription("int foo", new MockDatabase())

        then:
        type instanceof IntType
        type.additionalInformation == "foo"
    }

    def "fromDescription works without a database"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription("int(2)", null)

        then:
        type instanceof IntType
        type.getParameters().toList() == ["2"]
    }

    def "fromDescription rejects embedded information without a value"() {
        when:
        DataTypeFactory.getInstance().fromDescription("int{autoIncrement}", new MockDatabase())

        then:
        thrown(UnexpectedLiquibaseException)
    }

    def "fromDescription ignores empty parameter entries"() {
        when:
        def emptyParameter = DataTypeFactory.getInstance().fromDescription("decimal(10,)", new MockDatabase())
        def emptyBraces = DataTypeFactory.getInstance().fromDescription("int{}", new MockDatabase())

        then:
        emptyParameter instanceof DecimalType
        emptyParameter.getParameters().toList() == ["10"]
        emptyBraces instanceof IntType
        emptyBraces.getParameters().length == 0
    }

    @Unroll("#featureName: '#definition' on #database")
    def "fromDescription trims BYTE from char parameters except on Oracle"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription(definition, database)

        then:
        type.getParameters().toList() == expectedParameters

        where:
        definition              | database            | expectedParameters
        "char(10 BYTE)"         | new H2Database()    | ["10"]
        "char(10 BYTE)"         | new OracleDatabase()| ["10 BYTE"]
        "varchar(10 BYTE)"      | new H2Database()    | ["10"]
    }

    def "fromDescription applies only known constructor properties"() {
        when:
        def type = DataTypeFactory.getInstance().fromDescription("int{autoIncrement:true}", new MockDatabase())

        then:
        type instanceof IntType
        type.isAutoIncrement()
    }

    def "from(DataType) handles null and non-null values"() {
        given:
        def factory = DataTypeFactory.getInstance()

        expect:
        factory.from((liquibase.structure.core.DataType) null, new MockDatabase()) == null

        when:
        def type = factory.from(new liquibase.structure.core.DataType("int"), new MockDatabase())

        then:
        type instanceof IntType
    }

    def "from(DatabaseDataType) handles null and non-null values"() {
        given:
        def factory = DataTypeFactory.getInstance()

        expect:
        factory.from((DatabaseDataType) null, new MockDatabase()) == null

        when:
        def type = factory.from(new DatabaseDataType("varchar(10)"), new MockDatabase())

        then:
        type instanceof VarcharType
        type.getParameters().toList() == ["10"]
    }

    def "fromObject unwraps ValueNumeric values"() {
        when:
        def type = DataTypeFactory.getInstance().fromObject(
                new liquibase.change.ColumnConfig.ValueNumeric("1", 1), new MockDatabase())

        then:
        type instanceof IntType
    }

    @Unroll("#featureName: on #database")
    def "boolean literals are database specific"() {
        given:
        def factory = DataTypeFactory.getInstance()

        expect:
        factory.getTrueBooleanValue(database) == expectedTrue
        factory.getFalseBooleanValue(database) == expectedFalse

        where:
        database           | expectedTrue | expectedFalse
        new MockDatabase() | "TRUE"       | "FALSE"
        new H2Database()   | "TRUE"       | "FALSE"
    }

    def "a registered type that does not support the database falls back to UnknownType"() {
        given:
        def factory = new DataTypeFactory()
        factory.register(new UnsupportedDataType())

        when:
        def type = factory.fromDescription("unsupportedtype", new MockDatabase())

        then:
        type instanceof UnknownType
        type.name == "unsupportedtype"
    }

    def "the registry keeps looking for a supporting type when the first match does not support the database"() {
        given:
        def factory = new DataTypeFactory()
        factory.register(new UnsupportedDualDataType())
        factory.register(new SupportedDataType())

        when:
        def type = factory.fromDescription("dualtype", new MockDatabase())

        then:
        type instanceof SupportedDataType
    }

    def "unregister removes all mappings of a type name"() {
        given:
        def factory = new DataTypeFactory()
        factory.register(new SupportedDataType())

        expect:
        factory.fromDescription("dualtype", new MockDatabase()) instanceof SupportedDataType

        when:
        factory.unregister("dualtype")
        def type = factory.fromDescription("dualtype", new MockDatabase())

        then:
        type instanceof UnknownType
    }
}

class UnsupportedDataType extends LiquibaseDataType {

    UnsupportedDataType() {
        super("unsupportedtype", 0, 0)
    }

    @Override
    boolean supports(liquibase.database.Database database) {
        return false
    }

    @Override
    int getPriority() {
        return 10
    }

    @Override
    liquibase.change.core.LoadDataChange.LOAD_DATA_TYPE getLoadTypeName() {
        return liquibase.change.core.LoadDataChange.LOAD_DATA_TYPE.STRING
    }
}

class SupportedDataType extends LiquibaseDataType {

    SupportedDataType() {
        super("dualtype", 0, 0)
    }

    @Override
    int getPriority() {
        return 1
    }

    @Override
    liquibase.change.core.LoadDataChange.LOAD_DATA_TYPE getLoadTypeName() {
        return liquibase.change.core.LoadDataChange.LOAD_DATA_TYPE.STRING
    }
}

class UnsupportedDualDataType extends LiquibaseDataType {

    UnsupportedDualDataType() {
        super("dualtype", 0, 0)
    }

    @Override
    boolean supports(liquibase.database.Database database) {
        return false
    }

    @Override
    int getPriority() {
        return 10
    }

    @Override
    liquibase.change.core.LoadDataChange.LOAD_DATA_TYPE getLoadTypeName() {
        return liquibase.change.core.LoadDataChange.LOAD_DATA_TYPE.STRING
    }
}
