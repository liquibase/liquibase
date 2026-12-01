package liquibase.serializer.core.yaml

import liquibase.changelog.ChangeSet
import spock.lang.Specification

class YamlChangeLogSerializerBugFixRegressionTest extends Specification {

    def "append adds a changeset to an existing yaml changelog"() {
        given:
        def file = File.createTempFile("yaml-append", ".yaml")
        file.text = '''databaseChangeLog:
  - changeSet:
      id: existing
      author: author
'''
        def serializer = new YamlChangeLogSerializer()
        def changeSet = new ChangeSet("new", "author", false, false, null, null, null, null)

        when:
        serializer.append(changeSet, file)

        then:
        file.text.contains("existing")
        file.text.contains("new")

        cleanup:
        file.delete()
    }
}
