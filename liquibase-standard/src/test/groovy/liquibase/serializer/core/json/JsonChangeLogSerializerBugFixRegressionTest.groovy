package liquibase.serializer.core.json

import org.yaml.snakeyaml.Yaml
import spock.lang.Specification

class JsonChangeLogSerializerBugFixRegressionTest extends Specification {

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
