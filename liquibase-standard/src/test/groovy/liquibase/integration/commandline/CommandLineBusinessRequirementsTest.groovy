package liquibase.integration.commandline

import liquibase.GlobalConfiguration
import liquibase.Scope
import liquibase.changelog.visitor.DefaultChangeExecListener
import liquibase.database.core.H2Database
import liquibase.resource.ClassLoaderResourceAccessor
import spock.lang.Specification

import java.util.regex.Pattern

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
        when: "a fresh banner is rendered with the setting enabled and disabled"
        def withBanner = Scope.child([(GlobalConfiguration.SHOW_BANNER.key): true], {
            return new Banner().toString()
        } as Scope.ScopedRunnerWithReturn<String>)
        def withoutBanner = Scope.child([(GlobalConfiguration.SHOW_BANNER.key): false], {
            return new Banner().toString()
        } as Scope.ScopedRunnerWithReturn<String>)

        then: "the banner art is printed only when the setting is enabled"
        withBanner.contains("##")
        !withoutBanner.contains("##")

        and: "the startup line follows the localized resource bundle in any JVM locale"
        def startupMessage = ResourceBundle.getBundle("liquibase/i18n/liquibase-core").getString("starting.liquibase.at.timestamp")
        def startupRegex = startupMessage.split(/%(\d+\$)?s/).collect { Pattern.quote(it) }.join("(?s).*")
        withoutBanner.matches("(?s).*" + startupRegex + ".*")

        and: "version metadata is rendered"
        withBanner.contains("Liquibase")
    }
}
