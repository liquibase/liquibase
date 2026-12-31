package liquibase.serializer

import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

class SerializerBusinessRequirementsTest extends Specification {

    @Unroll
    def "changelog serializer factory resolves #extension and serializes a table"() {
        given:
        def serializer = ChangeLogSerializerFactory.getInstance().getSerializer(extension)
        def table = new Table(null, "PUBLIC", "ACCOUNT")

        when:
        def text = serializer.serialize(table, false)

        then:
        serializer != null
        serializer.validFileExtensions.contains(extension)
        text != null
        text.contains("ACCOUNT")

        where:
        extension << ["json", "xml", "yaml", "txt"]
    }

    def "unknown changelog serializer extension is rejected"() {
        when:
        ChangeLogSerializerFactory.getInstance().getSerializer("not-a-format")

        then:
        thrown(RuntimeException)
    }

    def "snapshot serializer factory resolves json serializer"() {
        expect:
        SnapshotSerializerFactory.getInstance().getSerializer("json") != null
    }
}
