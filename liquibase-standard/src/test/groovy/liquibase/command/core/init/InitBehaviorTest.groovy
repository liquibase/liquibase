package liquibase.command.core.init

import liquibase.exception.CommandExecutionException
import spock.lang.Specification
import spock.lang.Unroll

class InitBehaviorTest extends Specification {

    // ---- merged from InitGettersBugFixRegressionTest.groovy ----


    @Unroll
    def "filename getter rejects empty input '#input'"() {
        when:
        new FilenameGetter().validate(input)

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("cannot be empty")

        where:
        input << [null, "", "   "]
    }

    @Unroll
    def "directory getter rejects empty input '#input'"() {
        when:
        new DirectoryGetter().validate(input)

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("cannot be empty")

        where:
        input << [null, "", "   "]
    }

    def "filename getter still accepts a plain filename"() {
        expect:
        new FilenameGetter().validate("example-changelog")
    }

    // ---- merged from InitGettersCoverageTest.groovy ----


    def "directory getter accepts a missing directory and a writable directory"() {
        given:
        def existing = File.createTempDir()
        def missing = new File(existing, "nested/missing")

        expect:
        new DirectoryGetter().validate(missing.absolutePath)
        new DirectoryGetter().validate(existing.absolutePath)
        new DirectoryGetter().convert("dir") == "dir"
        new DirectoryGetter().describe() == "path to a directory"

        cleanup:
        existing.deleteDir()
    }

    def "directory getter rejects quoted paths, files and null"() {
        given:
        def file = File.createTempFile("init-dir", ".txt")

        when:
        new DirectoryGetter().validate(file.absolutePath)

        then:
        def fileError = thrown(IllegalArgumentException)
        fileError.message.contains("actually a file")

        when:
        new DirectoryGetter().validate('bad"path')

        then:
        thrown(IllegalArgumentException)

        when:
        new DirectoryGetter().validate(null)

        then:
        thrown(IllegalArgumentException)

        cleanup:
        file.delete()
    }

    def "filename getter rejects path elements and quotes"() {
        when:
        new FilenameGetter().validate("dir/file")

        then:
        def pathError = thrown(IllegalArgumentException)
        pathError.message.contains("path elements")

        when:
        new FilenameGetter().validate('bad"name')

        then:
        thrown(IllegalArgumentException)
    }

    @Unroll
    def "string getter allowEmpty=#allowEmpty validates '#input'"() {
        expect:
        new StringGetter(allowEmpty).validate(input) == expected

        where:
        allowEmpty | input | expected
        true       | null  | true
        true       | ""    | true
        false      | "x"   | true
        false      | ""    | false
        false      | null  | false
    }

    def "enum getter converts case-insensitively and describes options"() {
        given:
        def getter = new EnumGetter<>(InitProjectCommandStep.FileTypeEnum, true)

        expect:
        getter.convert("SQL") == InitProjectCommandStep.FileTypeEnum.sql
        getter.validate(InitProjectCommandStep.FileTypeEnum.sql)
        getter.describe() == "EnumGetter"

        when:
        getter.convert("nope")

        then:
        def error = thrown(IllegalArgumentException)
        error.message.contains("Could not find matching value")
    }

    def "enum getter respects case-sensitive conversion"() {
        given:
        def getter = new EnumGetter<>(InitProjectCommandStep.FileTypeEnum, false)

        expect:
        getter.convert("sql") == InitProjectCommandStep.FileTypeEnum.sql

        when:
        getter.convert("SQL")

        then:
        thrown(IllegalArgumentException)
    }

    def "init project util creates nested directories and validates files"() {
        given:
        def root = File.createTempDir()
        def nested = new File(root, "a/b")
        def file = File.createTempFile("init-file", ".txt", root)

        when:
        InitProjectUtil.createProjectDirectory(nested)

        then:
        nested.isDirectory()

        when:
        InitProjectUtil.validateProjectDirectory(file)

        then:
        thrown(CommandExecutionException)

        expect:
        InitProjectUtil.validateProjectDirectory(nested) == null

        cleanup:
        root.deleteDir()
    }

    def "init project util validates changelog file names"() {
        expect:
        InitProjectUtil.validateChangelogFilePath("example.yml") == null

        when:
        InitProjectUtil.validateChangelogFilePath("dir/example.yml")

        then:
        thrown(IllegalArgumentException)
    }

    def "prompting enum exposes defaults and options"() {
        expect:
        InitProjectPromptingEnum.PROJECT_DIR.defaultValue == "./"
        InitProjectPromptingEnum.FILETYPE.options.contains("sql")
        InitProjectPromptingEnum.JDBC_URL.uiMessage.contains("JDBC url")
    }
}
