package liquibase.integration.commandline

import spock.lang.Specification

class LiquibaseLauncherBusinessRequirementsTest extends Specification {

    static class LauncherAccess extends LiquibaseLauncher {
        static ClassLoader configure(ClassLoader parent, String[] args, List<URL> urls) {
            return LiquibaseLauncher.configureClassLoader(parent, args, urls)
        }
    }

    def "main fails clearly without a liquibase home"() {
        given:
        System.clearProperty("liquibase.home")

        when:
        LiquibaseLauncher.main([] as String[])

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("LIQUIBASE_HOME")
    }

    def "classloader configuration includes configured classpath entries"() {
        given:
        def directory = File.createTempDir("launcher-classpath", "")
        directory.deleteOnExit()

        when:
        def loader = LauncherAccess.configure(this.class.classLoader,
                ["--classpath=$directory".toString()] as String[], [])

        then:
        loader instanceof URLClassLoader
        ((URLClassLoader) loader).URLs.any { it.toString().contains(directory.name) }
    }

    def "missing classpath entry is rejected"() {
        when:
        LauncherAccess.configure(this.class.classLoader,
                ["--classpath=/definitely/missing/liquibase.jar"] as String[], [])

        then:
        thrown(IllegalArgumentException)
    }
}
