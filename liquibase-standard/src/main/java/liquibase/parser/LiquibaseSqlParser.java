package liquibase.parser;

import liquibase.changelog.ChangeSet;
import liquibase.database.Database;
import liquibase.plugin.Plugin;
import liquibase.util.StringClauses;

public interface LiquibaseSqlParser extends Plugin {

    StringClauses parse(String sqlBlock);

    StringClauses parse(String sqlBlock, boolean preserveWhitespace, boolean preserveComments);

    /**
     * @param changeSet the changeset associated with the sql being parsed. If not null, the changeset identifying
     *                  information should be included in any exceptions thrown if the sql cannot be parsed.
     */
    default StringClauses parse(String sqlBlock, boolean preserveWhitespace, boolean preserveComments, ChangeSet changeSet) {
        return parse(sqlBlock, preserveWhitespace, preserveComments);
    }

    /**
     * @param database the database the sql will run against, if known. Quoting rules differ between
     *                 databases (for example, a backslash escapes a quote in MySQL but is an ordinary
     *                 character in Oracle), so parsers may use it to tokenize string literals correctly.
     *                 May be null if the target database is not known.
     */
    default StringClauses parse(String sqlBlock, boolean preserveWhitespace, boolean preserveComments, ChangeSet changeSet, Database database) {
        return parse(sqlBlock, preserveWhitespace, preserveComments, changeSet);
    }

    int getPriority();
}
