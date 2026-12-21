package liquibase.resource

import spock.lang.Specification

import java.nio.file.ClosedFileSystemException
import java.nio.file.FileSystemNotFoundException
import java.nio.file.FileSystems
import spock.lang.Unroll

class ZipResourceAccessorTest extends Specification {

    ZipResourceAccessor simpleTestAccessor

    def setup() {
        simpleTestAccessor = new ZipResourceAccessor(new File(this.getClass().getClassLoader().getResource("simple-files.jar").toURI()))

    }

    def cleanup() {
        simpleTestAccessor.close()
    }

    @Unroll
    def "Cannot construct invalid values IllegalArgumentException"() {
        when:
        new ZipResourceAccessor(testFile)

        then:
        def e = thrown(exception)
        assert e.message.startsWith(expected)

        where:
        testFile                                                                                                             | exception                | expected
        null                                                                                                                 | IllegalArgumentException | "File must not be null"
        new File("/invalid/file.zip")                                                                                        | FileNotFoundException    | "Non-existent file: "
        new File("/invalid/file.jar")                                                                                        | FileNotFoundException    | "Non-existent file: "
        new File(this.getClass().getClassLoader().getResource("liquibase/resource/DirectoryResourceAccessor.class").toURI()) | IllegalArgumentException | "Not a jar or zip file: "
    }


    @Unroll("#featureName: #path")
    def "getAll"() {
        expect:
        simpleTestAccessor.getAll(path)*.getPath() == expected

        where:
        path                                 | expected
        "file-in-jar-root.txt"               | ["file-in-jar-root.txt"]
        "/file-in-jar-root.txt"              | ["file-in-jar-root.txt"]
        "\\file-in-jar-root.txt"             | ["file-in-jar-root.txt"]
        "com/example/jar/file-in-jar.txt"    | ["com/example/jar/file-in-jar.txt"]
        "com\\example\\jar\\file-in-jar.txt" | ["com/example/jar/file-in-jar.txt"]
        "/com/example/jar/file-in-jar.txt"   | ["com/example/jar/file-in-jar.txt"]
    }


    def "getAll returns empty if nothing matches"() {
        expect:
        simpleTestAccessor.getAll("com/example/invalid.txt").size() == 0
    }

    @Unroll
    def "list"() {
        expect:
        simpleTestAccessor.search(path, recursive)*.getPath() == expected

        where:
        path                     | recursive | expected
        "com/example"            | false     | ["com/example/file-in-jar.txt"]
        "com/example/everywhere" | false     | ["com/example/everywhere/other-file-everywhere.txt",
                                                "com/example/everywhere/file-everywhere.txt",]
        "com/example"            | true      | ["com/example/shared/file-in-jar.txt",
                                                "com/example/jar/file-in-jar.txt",
                                                "com/example/file-in-jar.txt",
                                                "com/example/everywhere/other-file-everywhere.txt",
                                                "com/example/everywhere/file-everywhere.txt",
        ]
    }

    def "close closes the filesystem it opened, which no one else can find"() {
        given:
        def jar = new File(this.getClass().getClassLoader().getResource("simple-files.jar").toURI())
        def accessor = new ZipResourceAccessor(jar)
        def resource = accessor.get("file-in-jar-root.txt")

        when:
        FileSystems.getFileSystem(URI.create("jar:" + jar.toURI()))

        then:
        thrown(FileSystemNotFoundException)

        when:
        accessor.close()
        resource.openInputStream()

        then:
        thrown(ClosedFileSystemException)

        cleanup:
        accessor?.close()
    }

    def describeLocations() {
        expect:
        simpleTestAccessor.describeLocations().size() == 1
        simpleTestAccessor.describeLocations()[0].replace("\\", "/").endsWith("target/test-classes/simple-files.jar")
    }

}
