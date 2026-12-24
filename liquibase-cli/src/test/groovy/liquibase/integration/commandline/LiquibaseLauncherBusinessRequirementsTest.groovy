package liquibase.integration.commandline

import spock.lang.Requires
import spock.lang.Specification

class LiquibaseLauncherBusinessRequirementsTest extends Specification {

    static class LauncherAccess extends LiquibaseLauncher {
        static ClassLoader configure(ClassLoader parent, String[] args, List<URL> urls) {
            return LiquibaseLauncher.configureClassLoader(parent, args, urls)
        }
    }

    // getSetting falls back to the LIQUIBASE_HOME environment variable; only the absence of both
    // sources reaches the missing-home guard
    @Requires({ System.getenv("LIQUIBASE_HOME") == null })
    def "main fails clearly without a liquibase home"() {
        given:
        def originalHome = System.getProperty("liquibase.home")
        System.clearProperty("liquibase.home")

        when:
        LiquibaseLauncher.main([] as String[])

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("LIQUIBASE_HOME")

        cleanup:
        if (originalHome != null) {
            System.setProperty("liquibase.home", originalHome)
        }
    }

    // getParameter reads the ambient liquibase.classpath setting before the --classpath argument
    @Requires({ System.getenv("LIQUIBASE_CLASSPATH") == null })
    def "classloader configuration includes configured classpath entries"() {
        given:
        def originalClasspath = System.getProperty("liquibase.classpath")
        System.clearProperty("liquibase.classpath")
        def directory = File.createTempDir("launcher-classpath", "")
        directory.deleteOnExit()

        when:
        def loader = LauncherAccess.configure(this.class.classLoader,
                ["--classpath=$directory".toString()] as String[], [])

        then:
        loader instanceof URLClassLoader
        ((URLClassLoader) loader).URLs.any { it.toString().contains(directory.name) }

        cleanup:
        if (originalClasspath != null) {
            System.setProperty("liquibase.classpath", originalClasspath)
        }
    }

    @Requires({ System.getenv("LIQUIBASE_CLASSPATH") == null })
    def "missing classpath entry is rejected"() {
        given:
        def originalClasspath = System.getProperty("liquibase.classpath")
        System.clearProperty("liquibase.classpath")

        when:
        LauncherAccess.configure(this.class.classLoader,
                ["--classpath=/definitely/missing/liquibase.jar"] as String[], [])

        then:
        thrown(IllegalArgumentException)

        cleanup:
        if (originalClasspath != null) {
            System.setProperty("liquibase.classpath", originalClasspath)
        }
    }
}
