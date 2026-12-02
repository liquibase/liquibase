package liquibase.resource

import spock.lang.Specification
import spock.lang.Unroll

class ResourceCoverageTest extends Specification {

    def "search options validate depth and trim filters"() {
        given:
        def options = new ResourceAccessor.SearchOptions()

        when:
        options.minDepth = 2
        options.maxDepth = 3
        options.trimmedEndsWithFilter = " yml "

        then:
        options.minDepth == 2
        options.maxDepth == 3
        options.endsWithFilter == "yml"
        options.endsWithFilterIsSet()
    }

    @Unroll
    def "search options reject negative #field"() {
        given:
        def options = new ResourceAccessor.SearchOptions()

        when:
        if (field == "minDepth") {
            options.minDepth = -1
        } else {
            options.maxDepth = -1
        }

        then:
        thrown(IllegalArgumentException)

        where:
        field << ["minDepth", "maxDepth"]
    }

    def "path resource writes create and append output"() {
        given:
        def file = File.createTempFile("resource-cov", ".txt")
        file.delete()
        def resource = new PathResource(file.absolutePath, file.toPath())

        when:
        resource.openOutputStream(new OpenOptions().setCreateIfNeeded(true).setTruncate(true)).withWriter { it.write("hello") }
        resource.openOutputStream(new OpenOptions().setCreateIfNeeded(false).setTruncate(false)).withWriter { it.write("world") }

        then:
        file.text == "helloworld"

        cleanup:
        file.delete()
    }

    def "path resource rejects directory and missing-file output"() {
        given:
        def directory = File.createTempDir()
        def directoryResource = new PathResource(directory.absolutePath, directory.toPath())
        def missing = new PathResource("/missing-resource", new File("/missing-resource").toPath())

        when:
        directoryResource.openOutputStream(new OpenOptions())

        then:
        thrown(FileNotFoundException)

        when:
        missing.openOutputStream(new OpenOptions().setCreateIfNeeded(false))

        then:
        thrown(IOException)

        cleanup:
        directory.deleteDir()
    }

    def "input stream list preserves insertion order"() {
        given:
        def first = new ByteArrayInputStream("a".getBytes())
        def second = new ByteArrayInputStream("b".getBytes())
        def list = new InputStreamList()

        when:
        list.add(URI.create("a"), first)
        list.add(URI.create("b"), second)

        then:
        list.size() == 2
        def iterated = []
        list.iterator().forEachRemaining { iterated << it }
        iterated[0].is(first)
        iterated[1].is(second)
    }

    def "path resources compare by their path"() {
        given:
        def path = java.nio.file.Paths.get("a.txt")
        def first = new PathResource("a.txt", path)
        def second = new PathResource("a.txt", path)

        expect:
        first == second
        first.hashCode() == second.hashCode()
        first.toString().contains("a.txt")
    }
}
