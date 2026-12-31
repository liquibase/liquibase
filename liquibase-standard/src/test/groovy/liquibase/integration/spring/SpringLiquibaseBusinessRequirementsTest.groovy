package liquibase.integration.spring

import org.springframework.jdbc.datasource.DriverManagerDataSource
import spock.lang.Specification

import javax.sql.DataSource
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement

class SpringLiquibaseBusinessRequirementsTest extends Specification {

    private DataSource dataSource
    private String url

    def setup() {
        url = "jdbc:h2:mem:spring-${UUID.randomUUID()};DB_CLOSE_DELAY=-1"
        def ds = new DriverManagerDataSource()
        ds.setUrl(url)
        ds.setUsername("sa")
        ds.setPassword("")
        ds.setDriverClassName("org.h2.Driver")
        dataSource = ds
    }

    private boolean tableExists(String name) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='PUBLIC' AND TABLE_NAME='" + name + "'")) {
            result.next()
            return result.getInt(1) > 0
        }
    }

    def "spring liquibase applies a changelog to the configured data source"() {
        when:
        def spring = new SpringLiquibase()
        spring.dataSource = dataSource
        spring.changeLog = "liquibase/integration/spring/spring-changelog.xml"
        spring.afterPropertiesSet()

        then:
        tableExists("SPRING_TABLE")
    }

    def "shouldRun false skips changelog execution"() {
        when:
        def spring = new SpringLiquibase()
        spring.dataSource = dataSource
        spring.changeLog = "liquibase/integration/spring/spring-changelog.xml"
        spring.shouldRun = false
        spring.afterPropertiesSet()

        then:
        !tableExists("SPRING_TABLE")
    }

    def "multi-tenant spring liquibase applies to configured schemas"() {
        when:
        def spring = new MultiTenantSpringLiquibase()
        spring.dataSource = dataSource
        spring.changeLog = "liquibase/integration/spring/spring-changelog.xml"
        spring.schemas = ["PUBLIC"]
        spring.afterPropertiesSet()

        then:
        tableExists("SPRING_TABLE")
    }
}
