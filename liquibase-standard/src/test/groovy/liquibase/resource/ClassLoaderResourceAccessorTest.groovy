package liquibase.resource

import liquibase.Scope
import liquibase.test.TestContext
import liquibase.util.StreamUtil
import spock.lang.Specification
import spock.lang.Unroll

import java.nio.file.ClosedFileSystemException
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

class ClassLoaderResourceAccessorTest extends Specification {

    def testResourceAccessor = new ClassLoaderResourceAccessor(new URLClassLoader(
            [
                    Thread.currentThread().getContextClassLoader().getResource("simple-files.jar"),
                    Thread.currentThread().getContextClassLoader().getResource("simple-files.zip"),
            ] as URL[],
            new URLClassLoader([
                    new File(TestContext.getInstance().findCoreJvmProjectRoot(), "/target/classes").toURL(),
                    new File(TestContext.getInstance().findCoreJvmProjectRoot(), "/target/test-classes").toURL(),
            ] as URL[]
            )
    ))

    def cleanup() {
        testResourceAccessor.close()
    }

    @Unroll
    def "getAll, checking content: #path"() {
        given:
        def resources = testResourceAccessor.getAll(path)

        expect:
        resources.size() == 1
        StreamUtil.readStreamAsString(resources.iterator().next().openInputStream()).split(/\r?\n/)[0] == expectedContent

        where:
        path                        | expectedContent
        "liquibase.properties"            | "# This is a sample liquibase.properties file for use by core unit tests. Its main purpose if to test the"
        "liquibase/empty.changelog.xml"   | "<databaseChangeLog xmlns=\"http://www.liquibase.org/xml/ns/dbchangelog\">"
        "file-in-zip-root.txt"            | "File in root"
        "com/example/zip/file-in-zip.txt" | "File in zip"
        "file-in-jar-root.txt"            | "File in root"
        "com/example/jar/file-in-jar.txt" | "File in jar"
        "com/example/jar/file-in-jar.txt" | "File in jar"
    }

    @Unroll
    def "getAll, doesn't exist: #path"() {
        expect:
        testResourceAccessor.getAll(path) == null

        where:
        path << ["invalid_file", "/invalid_file"]
    }

    def "getAll, multiple locations"() {
        expect:
        testResourceAccessor.getAll("com/example/everywhere/file-everywhere.txt").size() == 3
    }


    @Unroll
    def "search"() {
        expect:
        //have to resort them because different test runners may put classloader entries in different orders
        (testResourceAccessor.search(path, recursive)*.getPath()) as SortedSet == expectedValue as SortedSet

        where:
        [path, recursive, expectedValue] << [
                [
                        "com/example/jar", true,
                        [
                                "com/example/jar/file-in-jar.txt",
                        ]
                ],
                [
                        "com/example", true,
                        [
                                "com/example/changelog.xml",
                                "com/example/directory/file-in-directory.txt",
                                "com/example/everywhere/file-everywhere.txt",
                                "com/example/everywhere/other-file-everywhere.txt",
                                "com/example/file with space.txt",
                                "com/example/file-in-jar.txt",
                                "com/example/jar/file-in-jar.txt",
                                "com/example/liquibase/change/ChangeWithPrimitiveFields.class",
                                "com/example/file-in-zip.txt",
                                "com/example/liquibase/change/ColumnConfigExample.class",
                                "com/example/liquibase/change/ComputedConfig.class",
                                "com/example/liquibase/change/CreateTableExampleChange.class",
                                "com/example/liquibase/change/DefaultConstraintConfig.class",
                                "com/example/liquibase/change/IdentityConfig.class",
                                "com/example/liquibase/change/KeyColumnConfig.class",
                                "com/example/liquibase/change/PrimaryKeyConfig.class",
                                "com/example/liquibase/change/UniqueConstraintConfig.class",
                                "com/example/my-logic.sql",
                                "com/example/shared/file-in-jar.txt",
                                "com/example/shared/file-in-zip.txt",
                                "com/example/users.csv",
                                "com/example/zip/file-in-zip.txt"
                        ]
                ],
                [
                        "com/example", false,
                        [
                                "com/example/changelog.xml",
                                "com/example/file with space.txt",
                                "com/example/my-logic.sql",
                                "com/example/users.csv",
                                "com/example/file-in-jar.txt",
                                "com/example/file-in-zip.txt",
                        ]

                ],
                [
                        "com/example", false,
                        [
                                "com/example/changelog.xml",
                                "com/example/file with space.txt",
                                "com/example/my-logic.sql",
                                "com/example/users.csv",
                                "com/example/file-in-jar.txt",
                                "com/example/file-in-zip.txt",
                        ]
                ]
        ]
    }

    def "resources found by search stay readable until the accessor is closed, and it can search again after"() {
        given:
        // With directory entries, search() reaches the jar through getResources() as well as through the accessors
        // configured from the URLClassLoader's URLs, so searching again needs close() to reset both.
        def jar = createJarWithDirectoryEntries()
        def jarLoader = new URLClassLoader([jar.toURI().toURL()] as URL[], (ClassLoader) null)
        def accessor = new ClassLoaderResourceAccessor(jarLoader)

        when:
        def resources = accessor.search("com/example", true)

        then:
        resources*.getPath() == ["com/example/searched.txt"]
        StreamUtil.readStreamAsString(resources[0].openInputStream()) == "Searched"

        when:
        accessor.close()
        resources[0].openInputStream()

        then:
        thrown(ClosedFileSystemException)

        when:
        def searchedAgain = accessor.search("com/example", true)

        then:
        StreamUtil.readStreamAsString(searchedAgain[0].openInputStream()) == "Searched"

        cleanup:
        accessor?.close()
        jarLoader?.close()
    }

    def "search opens a jar once when the classloader lists it and also finds the path in it"() {
        given:
        def jar = createJarWithDirectoryEntries()
        def openedRoots = []
        def countingHandler = new ZipPathHandler() {
            @Override
            int getPriority(String root) {
                return root?.contains(jar.name) ? PRIORITY_SPECIALIZED + 1 : PRIORITY_NOT_APPLICABLE
            }

            @Override
            ResourceAccessor getResourceAccessor(String root) throws FileNotFoundException {
                openedRoots.add(root)
                return super.getResourceAccessor(root)
            }
        }
        def pathHandlerFactory = Scope.getCurrentScope().getSingleton(PathHandlerFactory)
        pathHandlerFactory.register(countingHandler)
        def jarLoader = new URLClassLoader([jar.toURI().toURL()] as URL[], (ClassLoader) null)
        def accessor = new ClassLoaderResourceAccessor(jarLoader)

        when:
        def resources = accessor.search("com/example", true)

        then:
        resources*.getPath() == ["com/example/searched.txt"]
        openedRoots.size() == 1

        cleanup:
        accessor?.close()
        jarLoader?.close()
        pathHandlerFactory?.removeInstance(countingHandler)
    }

    private static File createJarWithDirectoryEntries() {
        def jar = File.createTempFile("class-loader-resource-accessor", ".jar")
        jar.deleteOnExit()
        new JarOutputStream(new FileOutputStream(jar)).withCloseable { out ->
            out.putNextEntry(new JarEntry("com/"))
            out.putNextEntry(new JarEntry("com/example/"))
            out.putNextEntry(new JarEntry("com/example/searched.txt"))
            out.write("Searched".bytes)
            out.closeEntry()
        }
        return jar
    }
}
