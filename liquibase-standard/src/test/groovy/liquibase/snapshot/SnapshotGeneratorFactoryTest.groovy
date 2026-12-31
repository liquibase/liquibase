package liquibase.snapshot

import liquibase.database.Database
import liquibase.structure.core.Table
import spock.lang.Specification
import spock.lang.Unroll

class SnapshotGeneratorFactoryTest extends Specification {

    @Unroll
    def "hasForPrecondition searches nested objects unless the database supports efficient checks (efficient: #efficient)"() {
        given:
        def database = Mock(Database) {
            supportsEfficientPreconditionChecks() >> efficient
        }
        def example = new Table().setName("EXAMPLE")
        def factory = Spy(SnapshotGeneratorFactory)

        when:
        def exists = factory.hasForPrecondition(example, database)

        then:
        ignoreNestedCalls * factory.hasIgnoreNested(example, database) >> true
        nestedCalls * factory.has(example, database) >> true
        exists

        where:
        efficient | ignoreNestedCalls | nestedCalls
        true      | 1                 | 0
        false     | 0                 | 1
    }
}
