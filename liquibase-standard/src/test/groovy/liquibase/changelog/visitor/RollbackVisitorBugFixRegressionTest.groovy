package liquibase.changelog.visitor

import liquibase.change.core.SQLFileChange
import liquibase.changelog.ChangeSet
import spock.lang.Specification

class RollbackVisitorBugFixRegressionTest extends Specification {

    def "empty rollback check tolerates a sql file without a path"() {
        given:
        def changeSet = new ChangeSet("1", "author", false, false, "path.xml", null, null, null)
        def sqlFile = new SQLFileChange()
        changeSet.addRollbackChange(sqlFile)
        def visitor = new RollbackVisitor(new liquibase.database.core.H2Database())
        def method = RollbackVisitor.getDeclaredMethod("checkForEmptyRollbackFile", ChangeSet)
        method.setAccessible(true)

        when:
        method.invoke(visitor, changeSet)

        then:
        noExceptionThrown()
    }
}
