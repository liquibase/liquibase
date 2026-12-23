package liquibase.dbdoc

import liquibase.change.core.CreateTableChange
import liquibase.changelog.ChangeSet
import liquibase.database.Database
import liquibase.Scope
import liquibase.resource.PathHandlerFactory
import liquibase.resource.Resource
import liquibase.structure.core.Column
import liquibase.structure.core.DataType
import liquibase.structure.core.Index
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Files
import java.nio.file.Path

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
        column.setType(new DataType("int"))
        column.setNullable(true)
        column.setRemarks("column remarks " + MARKUP)
        table.addColumn(column)
        def index = new Index("idx " + MARKUP)
        index.setRelation(table)
        index.setUnique(false)
        index.addColumn(column)
        table.getIndexes().add(index)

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

    private Resource rootOutputDir() {
        return Scope.getCurrentScope().getSingleton(PathHandlerFactory).getResource(outputDir.toString())
    }

    private static String onlyFileUnder(Path dir) {
        def files = Files.walk(dir).filter { Files.isRegularFile(it) }.toList()
        assert files.size() == 1
        return files[0].text
    }
}
