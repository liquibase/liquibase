package liquibase.resource

import spock.lang.Specification

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PathResourceTest extends Specification {

    def "validate parent directory can be created successfully"() {
        when:
        String filePath = File.createTempFile("Test-", ".sql").getPath()
        Path rootChangeLogPath = Paths.get(filePath)

        def pathResource =  new PathResource("Test.sql", rootChangeLogPath)
        OutputStream outputStream = pathResource.openOutputStream(new OpenOptions())
        outputStream.write("test content".bytes)
        outputStream.close()

        then:
        Files.exists(rootChangeLogPath)

    }

    def "openOutputStream creates missing parent directories"() {
        given:
        Path root = Files.createTempDirectory("path-resource-test")
        Path target = root.resolve("nested/dir/changelog.sql")

        when:
        def pathResource = new PathResource("nested/dir/changelog.sql", target)
        pathResource.openOutputStream(new OpenOptions()).withCloseable {
            it.write("test content".bytes)
        }

        then:
        Files.readString(target) == "test content"

        cleanup:
        root.toFile().deleteDir()
    }

    def "zip-backed resources are read-only instead of throwing UnsupportedOperationException"() {
        given:
        File zip = File.createTempFile("changelogs", ".zip")
        new ZipOutputStream(new FileOutputStream(zip)).withCloseable { out ->
            out.putNextEntry(new ZipEntry("db/changelog.xml"))
            out.write("<databaseChangeLog/>".bytes)
            out.closeEntry()
        }
        def accessor = new ZipResourceAccessor(zip)
        def existing = accessor.get("db/changelog.xml")
        def sibling = existing.resolveSibling("new.sql")

        expect:
        !existing.isWritable()
        !sibling.isWritable()

        when: "writing a new entry next to an existing one"
        sibling.openOutputStream(new OpenOptions())

        then: "a clear checked IOException, not UnsupportedOperationException from Path.toFile()"
        def e = thrown(IOException)
        e.message.contains("read-only")

        when: "writing over an existing entry"
        existing.openOutputStream(new OpenOptions())

        then:
        def overwriteError = thrown(IOException)
        overwriteError.message.contains("read-only")

        cleanup:
        // ZipResourceAccessor.close() deliberately leaves the shared zip
        // file system open; this archive is unique to the test, so close
        // its file system explicitly before deleting the file.
        FileSystems.getFileSystem(URI.create("jar:" + zip.toURI())).close()
        zip.delete()
    }
}
