package liquibase.integration.commandline

import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.changelog.visitor.DefaultChangeExecListener
import liquibase.database.core.H2Database
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

class CommandLineBusinessRequirementsTest extends Specification {

    def "missing listener class returns null"() {
        expect:
        ChangeExecListenerUtils.getChangeExecListener(new H2Database(), new ClassLoaderResourceAccessor(), null, null) == null
    }

    def "default listener class is instantiated"() {
        when:
        def listener = ChangeExecListenerUtils.getChangeExecListener(
                new H2Database(), new ClassLoaderResourceAccessor(),
                ChangeExecListenerNoPropertiesOrDatabase.class.name, null)

        then:
        listener instanceof ChangeExecListenerNoPropertiesOrDatabase
    }

    def "missing listener properties file is reported"() {
        when:
        ChangeExecListenerUtils.getChangeExecListener(
                new H2Database(), new ClassLoaderResourceAccessor(),
                ChangeExecListenerNoPropertiesOrDatabase.class.name, "/does/not/exist/listener.properties")

        then:
        thrown(FileNotFoundException)
    }

    def "banner honors the banner configuration and includes version metadata"() {
        given:
        def banner = new Banner()

        when:
        def withBanner = Scope.child([(GlobalConfiguration.SHOW_BANNER.key): true], {
            return banner.toString()
        } as Scope.ScopedRunnerWithReturn<String>)
        def withoutBanner = Scope.child([(GlobalConfiguration.SHOW_BANNER.key): false], {
            return banner.toString()
        } as Scope.ScopedRunnerWithReturn<String>)

        then:
        withBanner.contains("Liquibase")
        withBanner != withoutBanner
        withoutBanner.contains("Starting Liquibase at")
    }
}
