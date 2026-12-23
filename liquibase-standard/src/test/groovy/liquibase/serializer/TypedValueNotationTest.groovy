package liquibase.serializer

import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.changelog.ChangeLogParameters
import liquibase.database.core.H2Database
import liquibase.parser.ChangeLogParserFactory
import liquibase.resource.DirectoryResourceAccessor
import liquibase.exception.TypedValueNotationException
import liquibase.exception.UnsupportedSnapshotObjectTypeException
import liquibase.parser.core.ParsedNode
import liquibase.precondition.core.SqlPrecondition
import liquibase.resource.SearchPathResourceAccessor
import liquibase.snapshot.RestoredDatabaseSnapshot
import liquibase.statement.DatabaseFunction
import liquibase.statement.SequenceNextValueFunction
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.ForeignKeyConstraintType
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.TempDir
import spock.lang.Unroll

import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean

class TypedValueNotationTest extends Specification {

    static final AtomicBoolean CANARY_INITIALIZED = new AtomicBoolean(false)

    static class InitCanary {
        static {
            CANARY_INITIALIZED.set(true)
        }

        InitCanary(String ignored) {
        }
    }

    static class ExtensionNumber extends Number {
        final String text

        ExtensionNumber(String text) { this.text = text }

        int intValue() { Integer.parseInt(text) }
        long longValue() { Long.parseLong(text) }
        float floatValue() { Float.parseFloat(text) }
        double doubleValue() { Double.parseDouble(text) }
    }

    static class FailingNumber extends Number {
        static {
            if (true) {
                throw new IllegalStateException("static init failed")
            }
        }

        FailingNumber(String ignored) {}

        int intValue() { 0 }
        long longValue() { 0 }
        float floatValue() { 0 }
        double doubleValue() { 0 }
    }

    static class ExtensionDate extends Date {
        ExtensionDate(long time) { super(time) }
    }

    @TempDir
    Path tempDir

    def setup() {
        CANARY_INITIALIZED.set(false)
    }

    @Unroll
    def "reads #notation as #expected"() {
        expect:
        def value = TypedValueNotation.read(notation)
        value == expected
        value.getClass() == expected.getClass()

        where:
        notation                                                    | expected
        "5!{java.lang.Integer}"                                     | 5
        "7!{java.lang.Short}"                                       | (short) 7
        "12345678901234567890!{java.math.BigInteger}"               | new BigInteger("12345678901234567890")
        "1.5!{java.math.BigDecimal}"                                | new BigDecimal("1.5")
        "0!{java.lang.String}"                                      | "0"
        "true!{java.lang.Boolean}"                                  | Boolean.TRUE
        "now()!{liquibase.statement.DatabaseFunction}"              | new DatabaseFunction("now()")
        "seq!{liquibase.statement.SequenceNextValueFunction}"       | new SequenceNextValueFunction("seq")
        "importedKeyCascade!{liquibase.structure.core.ForeignKeyConstraintType}" | ForeignKeyConstraintType.importedKeyCascade
        "BYTE!{liquibase.structure.core.DataType\$ColumnSizeUnit}"  | DataType.ColumnSizeUnit.BYTE
        "plain text"                                                | "plain text"
    }

    def "reads dates"() {
        expect:
        TypedValueNotation.read("2026-01-31T10:15:30!{java.sql.Timestamp}") instanceof java.sql.Timestamp
        TypedValueNotation.read("2026-01-31!{java.sql.Date}") instanceof java.sql.Date
    }

    @Unroll
    def "rejects #typeName without creating a file"() {
        given:
        def target = tempDir.resolve("canary.txt")

        when:
        TypedValueNotation.read(target.toString() + "!{" + typeName + "}")

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("names a type Liquibase does not read")
        e.message.contains(typeName)
        !target.toFile().exists()

        where:
        typeName << ["java.io.FileOutputStream", "java.io.FileWriter", "java.util.concurrent.TimeUnit"]
    }

    def "a class that is not on the classpath is reported and the message points at installing the extension"() {
        when:
        TypedValueNotation.read("x!{com.example.DoesNotExist}")

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("names a class that is not on the classpath")
        e.message.contains("install that extension")
        !e.message.contains("trustedValueClasses")
    }

    def "trustedValueClasses adds a listed enum type"() {
        when:
        def value = Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): " java.util.concurrent.TimeUnit , com.example.Other"], {
            TypedValueNotation.read("SECONDS!{java.util.concurrent.TimeUnit}")
        } as Scope.ScopedRunnerWithReturn)

        then:
        value == java.util.concurrent.TimeUnit.SECONDS
    }

    def "trustedValueClasses adds a listed number type"() {
        when:
        def value = Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): ExtensionNumber.name], {
            TypedValueNotation.read("42!{" + ExtensionNumber.name + "}")
        } as Scope.ScopedRunnerWithReturn)

        then:
        value instanceof ExtensionNumber
        value.intValue() == 42
    }

    def "a trusted class whose static initializer fails is reported as an unreadable value"() {
        when:
        Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): FailingNumber.name], {
            TypedValueNotation.read("1!{" + FailingNumber.name + "}")
        } as Scope.ScopedRunnerWithReturn)

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("cannot be read as")
    }

    def "trustedValueClasses adds a listed date type"() {
        when:
        def value = Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): ExtensionDate.name], {
            TypedValueNotation.read("2026-01-31T10:15:30!{" + ExtensionDate.name + "}")
        } as Scope.ScopedRunnerWithReturn)

        then:
        value instanceof ExtensionDate
    }

    def "unlisted number and date types from extensions are rejected"() {
        when:
        TypedValueNotation.read("42!{" + typeName + "}")

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("names a type Liquibase does not read")

        where:
        typeName << [ExtensionNumber.name, ExtensionDate.name]
    }

    def "trustedValueClasses keeps the built-in types"() {
        expect:
        Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): "java.util.concurrent.TimeUnit"], {
            TypedValueNotation.read("5!{java.lang.Integer}")
        } as Scope.ScopedRunnerWithReturn) == 5
    }

    def "trustedValueClasses cannot add a class that is not an enum, number or date"() {
        given:
        def target = tempDir.resolve("listed-canary.txt")

        when:
        Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): "java.io.FileOutputStream"], {
            TypedValueNotation.read(target.toString() + "!{java.io.FileOutputStream}")
        } as Scope.ScopedRunnerWithReturn)

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("only enum, number and date classes can be trusted")
        e.message.contains("liquibase.trustedValueClasses")
        e.message.contains("Remove java.io.FileOutputStream")
        !target.toFile().exists()
    }

    def "rejection message names the type and the setting"() {
        when:
        TypedValueNotation.read("SECONDS!{java.util.concurrent.TimeUnit}")

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("!{java.util.concurrent.TimeUnit}")
        e.message.contains("liquibase.trustedValueClasses")
        e.message.contains("java.util.concurrent.TimeUnit")
    }

    def "does not initialize a rejected class"() {
        when:
        TypedValueNotation.read("x!{" + InitCanary.name + "}")

        then:
        thrown(TypedValueNotationException)
        !CANARY_INITIALIZED.get()
    }

    def "reports a value that cannot be read as its type"() {
        when:
        TypedValueNotation.read("not-a-number!{java.lang.Integer}")

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("cannot be read as")
        !e.message.contains("not-a-number")
        e.cause == null
    }

    def "trustedValueClasses takes nested classes with a dollar sign"() {
        when:
        def value = Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): listed], {
            TypedValueNotation.read("RUNNABLE!{java.lang.Thread\$State}")
        } as Scope.ScopedRunnerWithReturn)

        then:
        value == Thread.State.RUNNABLE

        where:
        listed = "java.lang.Thread\$State"
    }

    def "a nested class listed with a dot is not matched"() {
        when:
        Scope.child([(GlobalConfiguration.TRUSTED_VALUE_CLASSES.key): "java.lang.Thread.State"], {
            TypedValueNotation.read("RUNNABLE!{java.lang.Thread\$State}")
        } as Scope.ScopedRunnerWithReturn)

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("names a type Liquibase does not read")
        e.message.contains("Outer\$Inner")
    }

    def "precondition loading rejects a disallowed type before the precondition runs"() {
        given:
        def target = tempDir.resolve("precondition-canary.txt")
        def node = new ParsedNode(null, "sqlCheck")
        node.addChild(null, "expectedResult", target.toString() + "!{java.io.FileOutputStream}")
        node.setValue("select 1")

        when:
        new SqlPrecondition().load(node, new SearchPathResourceAccessor("."))

        then:
        def e = thrown(Exception)
        causeChain(e).any { it instanceof TypedValueNotationException && it.message.contains("names a type Liquibase does not read") }
        !target.toFile().exists()
    }

    @Unroll
    def "parsing a #format changelog with a disallowed type is rejected and creates no file"() {
        given:
        def target = tempDir.resolve("parser-canary-" + format + ".txt")
        def changelogFile = tempDir.resolve("changelog." + format)
        changelogFile.toFile().text = template.replace("TARGET", target.toString().replace("\\", "/"))
        def parser = ChangeLogParserFactory.getInstance().getParser(changelogFile.fileName.toString(), new DirectoryResourceAccessor(tempDir.toFile()))

        when:
        parser.parse(changelogFile.fileName.toString(), new ChangeLogParameters(), new DirectoryResourceAccessor(tempDir.toFile()))

        then:
        def e = thrown(Exception)
        causeChain(e).any { it instanceof TypedValueNotationException && it.message.contains("names a type Liquibase does not read") }
        !target.toFile().exists()

        where:
        format | template
        "xml"  | '''<?xml version="1.0" encoding="UTF-8"?>
<databaseChangeLog xmlns="http://www.liquibase.org/xml/ns/dbchangelog"
    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
    xsi:schemaLocation="http://www.liquibase.org/xml/ns/dbchangelog http://www.liquibase.org/xml/ns/dbchangelog/dbchangelog-latest.xsd">
  <changeSet id="1" author="test">
    <preConditions><sqlCheck expectedResult="TARGET!{java.io.FileOutputStream}">select 1</sqlCheck></preConditions>
    <createTable tableName="t1"><column name="id" type="int"/></createTable>
  </changeSet>
</databaseChangeLog>
'''
        "yaml" | '''databaseChangeLog:
  - changeSet:
      id: 1
      author: test
      preConditions:
        - sqlCheck:
            expectedResult: "TARGET!{java.io.FileOutputStream}"
            sql: select 1
      changes:
        - createTable:
            tableName: t1
            columns:
              - column:
                  name: id
                  type: int
'''
        "json" | '''{"databaseChangeLog": [
  {"changeSet": {
    "id": "1", "author": "test",
    "preConditions": [
      {"sqlCheck": {"expectedResult": "TARGET!{java.io.FileOutputStream}", "sql": "select 1"}}
    ],
    "changes": [
      {"createTable": {"tableName": "t1", "columns": [{"column": {"name": "id", "type": "int"}}]}}
    ]
  }}
]}
'''
    }

    def "column auto-increment loading reads allowed values and rejects others"() {
        given:
        def target = tempDir.resolve("autoincrement-canary.txt")
        def good = new ParsedNode(null, "autoIncrementInformation")
        good.addChild(null, "startWith", "5!{java.math.BigInteger}")
        def bad = new ParsedNode(null, "autoIncrementInformation")
        bad.addChild(null, "startWith", target.toString() + "!{java.io.FileOutputStream}")

        when:
        def info = new Column.AutoIncrementInformation()
        info.load(good, new SearchPathResourceAccessor("."))

        then:
        info.startWith == BigInteger.valueOf(5)

        when:
        new Column.AutoIncrementInformation().load(bad, new SearchPathResourceAccessor("."))

        then:
        def e = thrown(TypedValueNotationException)
        e.message.contains("names a type Liquibase does not read")
        !target.toFile().exists()
    }

    def "snapshot loading rejects an object type that is not a database object, without initializing it"() {
        given:
        def objects = new ParsedNode(null, "objects")
        objects.addChild(new ParsedNode(null, InitCanary.name))
        def snapshot = new RestoredDatabaseSnapshot(new H2Database())

        when:
        snapshot.loadObjects([:], [:], objects, new SearchPathResourceAccessor("."))

        then:
        def e = thrown(UnsupportedSnapshotObjectTypeException)
        e.message.contains("is not a Liquibase database object type")
        !CANARY_INITIALIZED.get()
    }

    def "snapshot loading rejects an object type that is not on the classpath"() {
        given:
        def objects = new ParsedNode(null, "objects")
        objects.addChild(new ParsedNode(null, "com.example.ext.MissingObject"))
        def snapshot = new RestoredDatabaseSnapshot(new H2Database())

        when:
        snapshot.loadObjects([:], [:], objects, new SearchPathResourceAccessor("."))

        then:
        def e = thrown(UnsupportedSnapshotObjectTypeException)
        e.message.contains("that class is not on the classpath")
    }

    def "snapshot loading still accepts database object types"() {
        given:
        def objects = new ParsedNode(null, "objects")
        def table = new ParsedNode(null, "table")
        table.addChild(null, "snapshotId", "1")
        table.addChild(null, "name", "T1")
        def tables = new ParsedNode(null, Table.name)
        tables.addChild(table)
        objects.addChild(tables)
        def snapshot = new RestoredDatabaseSnapshot(new H2Database())
        Map loaded = [:]

        when:
        snapshot.loadObjects(loaded, [:], objects, new SearchPathResourceAccessor("."))

        then:
        loaded.size() == 1
        loaded.values().first() instanceof Table
    }

    private static List<Throwable> causeChain(Throwable e) {
        def chain = []
        while (e != null && !chain.contains(e)) {
            chain << e
            e = e.cause
        }
        return chain
    }
}
