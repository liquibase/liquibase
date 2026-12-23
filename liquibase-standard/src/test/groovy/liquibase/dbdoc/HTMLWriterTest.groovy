package liquibase.dbdoc

import liquibase.change.core.CreateTableChange
import liquibase.change.core.RawSQLChange
import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.Database
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.Scope
import liquibase.resource.PathHandlerFactory
import liquibase.resource.Resource
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.ForeignKey
import liquibase.structure.core.Index
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager

class HTMLWriterTest extends Specification {

    static final String MARKUP = "<b a=\"1\" c='2'>&"
    static final String ESCAPED = "&lt;b a=&quot;1&quot; c=&#39;2&#39;&gt;&amp;"

    @TempDir
    Path outputDir

    Database database = Mock(Database)

    def "table details escape names and remarks read from the database"() {
        given:
        def table = new Table(null, "public", "orders " + MARKUP)
        table.setRemarks("table remarks " + MARKUP)
        def column = new Column("col " + MARKUP)
        column.setRelation(table)
        column.setType(new DataType("type " + MARKUP))
        column.setNullable(true)
        column.setRemarks("column remarks " + MARKUP)
        table.addColumn(column)
        def index = new Index("idx " + MARKUP)
        index.setRelation(table)
        index.setUnique(false)
        index.addColumn(column)
        table.getIndexes().add(index)
        def foreignKey = new ForeignKey("fk " + MARKUP)
        foreignKey.setForeignKeyTable(table)
        foreignKey.setForeignKeyColumns([column])
        foreignKey.setPrimaryKeyTable(new Table(null, "public", "parent " + MARKUP))
        foreignKey.setPrimaryKeyColumns([new Column("pk " + MARKUP)])
        table.setAttribute("outgoingForeignKeys", [foreignKey])

        when:
        def out = new StringWriter()
        new TableWriter(rootOutputDir(), database).writeCustomHTML(out, table, null, database)
        def html = out.toString()

        then:
        !html.contains(MARKUP)
        !html.contains("<b a=")
        html.contains("table remarks " + ESCAPED)
        html.contains("column remarks " + ESCAPED)
        html.contains(">col " + ESCAPED + "</A>")
        html.contains("idx " + ESCAPED)
        html.contains("type " + ESCAPED)
        html.contains("fk " + ESCAPED)
        html.contains("parent " + ESCAPED)
        html.contains("pk " + ESCAPED)
    }

    def "page title, footer and change list escape values read from the changelog"() {
        given:
        def changeSet = new ChangeSet("id " + MARKUP, "author " + MARKUP, false, false, "path " + MARKUP, null, null, null)
        changeSet.setComments("comment " + MARKUP)
        def change = new CreateTableChange()
        change.setTableName("created " + MARKUP)
        change.setChangeSet(changeSet)
        changeSet.addChange(change)
        database.getRunStatus(changeSet) >> ChangeSet.RunStatus.NOT_RAN
        database.toString() >> "database " + MARKUP

        when:
        new AuthorWriter(rootOutputDir(), database)
                .writeHTML("author " + MARKUP, null, [change], "changelog " + MARKUP)
        def html = onlyFileUnder(outputDir)

        then:
        !html.contains(MARKUP)
        !html.contains("<b a=")
        html.contains("<title>Changes created by author author " + ESCAPED + "</title>")
        html.contains("<H2>Changes created by author author " + ESCAPED + "</H2>")
        html.contains("parent.document.title=document.title;")
        html.contains("changelog " + ESCAPED)
        html.contains("database " + ESCAPED)
        html.contains("id " + ESCAPED)
        html.contains(">author " + ESCAPED + "</a>")
        html.contains(">path " + ESCAPED + "</a>")
        html.contains("comment " + ESCAPED)
        html.contains("created " + ESCAPED)
    }

    def "list page escapes schema and object names"() {
        given:
        def table = new Table(null, "schema " + MARKUP, "orders " + MARKUP)

        when:
        new TableListWriter(rootOutputDir()).writeHTML(new TreeSet([table]))
        def html = outputDir.resolve("currenttables.html").text

        then:
        !html.contains(MARKUP)
        !html.contains("<b a=")
        html.contains("schema " + ESCAPED)
        html.contains("orders " + ESCAPED)
    }

    def "escaping writer escapes every write"() {
        given:
        def out = new StringWriter()
        def writer = new HtmlEscapingWriter(out)

        when:
        writer.write("select '<a>' ")
        writer.write("x<y>".toCharArray(), 1, 2)
        writer.write((int) ('&' as char))
        writer.append(" \"q\"")

        then:
        out.toString() == "select &#39;&lt;a&gt;&#39; &lt;y&amp; &quot;q&quot;"
    }

    def "escaping writer keeps a surrogate pair split across writes"() {
        given:
        def out = new StringWriter()
        def writer = new HtmlEscapingWriter(out)

        when:
        writer.write("a\uD83D")
        writer.write("\uDE00b")
        writer.close()

        then:
        out.toString() == "a&#128512;b"
    }

    def "escaping writer keeps a surrogate pair split around an empty write"() {
        given:
        def out = new StringWriter()
        def writer = new HtmlEscapingWriter(out)

        when:
        writer.write("a\uD83D")
        writer.write("")
        writer.write(new char[0], 0, 0)
        writer.write("\uDE00b")
        writer.close()

        then:
        out.toString() == "a&#128512;b"
    }

    def "escaping writer writes an unpaired surrogate on close"() {
        given:
        def out = new StringWriter()
        def writer = new HtmlEscapingWriter(out)

        when:
        writer.write("a\uD83D")
        writer.close()

        then:
        out.toString() == "a&#55357;"
    }

    def "pending sql page escapes the sql of the changesets"() {
        given:
        def h2 = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(
                new JdbcConnection(DriverManager.getConnection("jdbc:h2:mem:" + UUID.randomUUID())))
        def changeLog = new DatabaseChangeLog("changelog.xml")
        def changeSet = new ChangeSet("1", "author", false, false, "changelog.xml", null, null, changeLog)
        def change = new RawSQLChange("select 'sql " + MARKUP + "'")
        change.setChangeSet(changeSet)
        changeSet.addChange(change)

        when:
        new PendingSQLWriter(rootOutputDir(), h2, changeLog).writeHTML("sql", null, [change], "changelog.xml")
        def html = onlyFileUnder(outputDir)

        then:
        !html.contains(MARKUP)
        !html.contains("<b a=")
        html.contains("select &#39;sql " + ESCAPED + "&#39;")
        html.contains("<code><pre><a name='")

        cleanup:
        h2?.close()
    }

    private Resource rootOutputDir() {
        return Scope.getCurrentScope().getSingleton(PathHandlerFactory).getResource(outputDir.toString())
    }

    private static String onlyFileUnder(Path dir) {
        def files = Files.walk(dir).filter { Files.isRegularFile(it) }.toList()
        assert files.size() == 1
        return files[0].text
    }
}
