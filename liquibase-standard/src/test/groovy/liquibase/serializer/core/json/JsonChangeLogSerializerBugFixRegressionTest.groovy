package liquibase.serializer.core.json

import liquibase.changelog.ChangeSet
import org.yaml.snakeyaml.Yaml
import spock.lang.Specification

class JsonChangeLogSerializerBugFixRegressionTest extends Specification {

    def "append keeps strict json and preserves existing entries"() {
        given:
        def file = File.createTempFile("json-append", ".json")
        file.text = '{"databaseChangeLog":[{"changeSet":{"id":"existing","author":"author"}}]}'
        def serializer = new JsonChangeLogSerializer()
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        serializer.append(changeSet, file)
        def parsed = new Yaml().load(file.text)

        then:
        file.text.trim().startsWith("{")
        !file.text.contains("databaseChangeLog:\n")
        parsed.databaseChangeLog.size() == 2
        parsed.databaseChangeLog[0].changeSet.id == "existing"
        parsed.databaseChangeLog[1].changeSet.id == "new"

        cleanup:
        file.delete()
    }

    def "null child list writes an empty databaseChangeLog"() {
        given:
        def out = new ByteArrayOutputStream()

        when:
        new JsonChangeLogSerializer().write(null, out)

        then:
        def parsed = new Yaml().load(out.toString())
        parsed.databaseChangeLog == []
    }
}
