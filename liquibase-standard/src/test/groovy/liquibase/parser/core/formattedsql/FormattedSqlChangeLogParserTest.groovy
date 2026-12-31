package liquibase.parser.core.formattedsql

import liquibase.Contexts
import liquibase.LabelExpression
import liquibase.Scope
import liquibase.change.AbstractSQLChange
import liquibase.change.core.EmptyChange
import liquibase.change.core.RawSQLChange
import liquibase.changelog.ChangeLogParameters
import liquibase.changelog.ChangeSet
import liquibase.changelog.DatabaseChangeLog
import liquibase.database.core.MockDatabase
import liquibase.exception.ChangeLogParseException
import liquibase.exception.UnexpectedLiquibaseException
import liquibase.license.LicenseServiceUtils
import liquibase.logging.core.BufferedLogService
import liquibase.precondition.core.PreconditionContainer
import liquibase.precondition.core.SqlPrecondition
import liquibase.resource.ResourceAccessor
import liquibase.servicelocator.LiquibaseService
import liquibase.test.JUnitResourceAccessor
import liquibase.util.StringUtil
import org.hamcrest.Matchers
import spock.lang.Specification
import spock.lang.Unroll

import java.util.logging.Level

import static spock.util.matcher.HamcrestSupport.that

class FormattedSqlChangeLogParserTest extends Specification {

    private static final String VALID_CHANGELOG = """
--liquibase formatted sql

--property name:idProp value:1
--property name:authorProp value:nvoxland
--property nAmE:tableNameProp value:table1
--property name:runwith value: sqlplus


--changeset \${authorProp}:\${idProp}
select * from \${tableNameProp};


--changeset "n voxland":"change 2" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

--rollback delete from table1;
--rollback drop table table1;

--ChangeSet nvoxland:3
create table table2 (
    id int primary key
);
create table table3 (
    id int primary key
);
--rollback drop table table2;

--ChangeSet alwyn:4
select (*) from table2;
--rollback not required

--ChangeSet nvoxland:5
select (*) from table2;
--rollback not required

--ChangeSet paikens:6
create table \${tablename} (
    id int primary key
);
--rollback drop table \${tablename};

-- changeset mysql:1
-- comment: this is a comment
create table mysql_boo (
    id int primary key
);
-- rollback drop table mysql_boo;

-- changeset multicontext:1 contextFilter:first,second,third
select 1;

--changeset bboisvert:with_preconditions
--preconditions onFail:MARK_RAN onerror:HALT onUpdateSql:FAIL
--precondition-sql-check expectedResult:"0 table(s)" select count(*) || ' table(s)' from information_schema.tables where table_name = 'my_table'
--precondition-sql-check expectedresult:0 select count(*) from information_schema.columns where table_name = 'my_table' and column_name = 'id'
create table my_table (
    id int primary key
);
-- rollback drop table my_table;

--changeset complexContext:1 contextFilter:"a or b"
select 1

-- changeset the_user:the_user-1 runWith:\${runWith} runWithSpoolFile:out.spool
create table table2 (
    id int primary key
);

--changeset Mike:CREATE_PROCEDURE_[dbo].[CustOrderHist1]
CREATE PROCEDURE dbo.CustOrderHist1 @CustomerID nchar(5)
AS
SELECT ProductName, Total=SUM(Quantity)
FROM Products P, [Order Details] OD, Orders O, Customers C
WHERE C.CustomerID = @CustomerID
AND C.CustomerID = O.CustomerID AND O.OrderID = OD.OrderID AND OD.ProductID = P.ProductID
GROUP BY ProductName;
--rollback DROP PROCEDURE [dbo].[CustOrderHist1];

--changeset Mike:CREATE_PROCEDURE_[dbo].[CustOrderHist1].999
CREATE PROCEDURE dbo.CustOrderHist999 @CustomerID nchar(5)
AS
SELECT ProductName, Total=SUM(Quantity)
FROM Products P, [Order Details] OD, Orders O, Customers C
WHERE C.CustomerID = @CustomerID
AND C.CustomerID = O.CustomerID AND O.OrderID = OD.OrderID AND OD.ProductID = P.ProductID
GROUP BY ProductName;
--rollback DROP PROCEDURE [dbo].[CustOrderHist999];

-- changeset the_user:the_user|1 runWith:\${runWith}
create table table22 (
    id int primary key
);

-- changeset the_user:the_user!1 runWith:\${runWith}
create table table33 (
    id int primary key
);

-- changeset the_user:{the_user-1} runWith:\${runWith}
create table table44 (
    id int primary key
);

-- changeset the_user:{the_user?1} runWith:\${runWith}
create table table55 (
    id int primary key
);

-- changeset the_user:{(the_user?1)} runWith:\${runWith}
create table table66 (
    id int primary key
);

-- changeset the_user:{^the_user\\1} runWith:\${runWith}
create table table77 (
    id int primary key
);

-- changeset the_user:<the_user> runWith:\${runWith}
create table table88 (
    id int primary key
);

-- changeset the_user:+the_user+ runWith:\${runWith}
create table table99 (
    id int primary key
);

-- changeset the_user:theid context:oldstyle
create table old_style_context (
    id int primary key
);

-- changeset the_user:create
create table test_table (
    id int primary key
);

-- rollback drop table test_table;

-- changeset the_user:create_rollback
alter table test_table add column name varchar(20);

-- rollback changesetId:create changeSetAuthor:the_user

-- changeset the_user:create_rollback2
alter table test_table add column name2 varchar(20);

-- rollback changesetId:create changeSetAuthor:the_user

--changeset nvoxland::4
create table table222 (
    id int primary key
);
create table table333 (
    id int primary key
);
--rollback drop table table222;

""".trim()

    private static final String VALID_CHANGELOG_WITH_IGNORE_PROP = """
--liquibase formatted sql
-- changeset sk:1 ignore:true
create table changeSetToIgnore (
    id int primary key
);
--rollback drop table changeSetToIgnore;

""".trim()

    private static final String END_DELIMITER_CHANGELOG = """
--liquibase formatted sql

-- changeset abcd:1 runOnChange:true endDelimiter:/ rollbackEndDelimiter:;
CREATE OR REPLACE PROCEDURE any_procedure_name is
BEGIN
    DBMS_MVIEW.REFRESH('LEAD_INST_FOS_MV', method => '?', atomic_refresh => FALSE, out_of_place => true);
END reany_procedure_name;
/


grant /*Beware, this comment should not be seen as a delimiter! */
    execute on any_procedure_name to ANY_USER1
/
grant execute on any_procedure_name to ANY_USER2
/
grant execute on any_procedure_name to ANY_USER3
/
-- rollback drop PROCEDURE refresh_all_fos_permission_views/
"""

    private static final String ANOTHER_END_DELIMITER_CHANGELOG =
"""
--liquibase formatted sql

--changeset jlyle:mytest stripComments:false runOnChange:true runAlways:true endDelimiter:/ rollbackEndDelimiter:;

select 1 from sys.dual
/

select 1 from sys.dual
/

select 1 from sys.dual
/

begin
    null;
end;
/

-- rollback drop PROCEDURE refresh_all_fos_permission_views/ ;
"""

    private static final String VALID_CHANGELOG_WITH_LEAD_SPACES =
"""
  --liquibase formatted sql

--property name:idProp value:1
--property name:authorProp value:nvoxland
--property nAmE:tableNameProp value:table1
--property name:runwith value: sqlplus


--changeset \${authorProp}:\${idProp}
select * from \${tableNameProp};


--changeset "n voxland":"change 2" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

--rollback delete from table1;
--rollback drop table table1;
"""

    private static final String INVALID_CHANGESET_ID =
"""
--changeset nvoxland:: ::sid
create table table222 (
    id int primary key
);
"""
    private static final String INVALID_CHANGELOG = "select * from table1"
    private static final String INVALID_CHANGELOG_INVALID_PRECONDITION =
            "--liquibase formatted sql\n" +
            "\n" +
            "--changeset bboisvert:invalid_precondition\n" +
            "--precondition-invalid-type 123\n" +
            "select 1;"

    private static final String INVALID_CHANGELOG_INVALID_PRECONDITION_PATTERN =
            "--liquibase formatted sql\n" +
                    "\n" +
                    "--changeset bboisvert:invalid_precondition\n" +
                    "-precondition 123\n" +
                    "select 1;"

    private static final String VALID_ALL_CAPS_CHANGELOG =
"""--LIQUIBASE FORMATTED SQL

--CHANGESET SOME_USER:ALL_CAPS_SCRIPT_1
CREATE TABLE ALL_CAPS_TABLE_1 (
    ID INT PRIMARY KEY AUTO_INCREMENT NOT NULL,
    NAME VARCHAR(50) NOT NULL,
    ADDRESS1 VARCHAR(50),
    ADDRESS2 VARCHAR(50),
    CITY VARCHAR(30)
)

--CHANGESET SOME_USER:ALL_CAPS_SCRIPT_2
CREATE TABLE ALL_CAPS_TABLE_2 (
    ID INT PRIMARY KEY AUTO_INCREMENT NOT NULL,
    NAME VARCHAR(50) NOT NULL,
    ADDRESS1 VARCHAR(50),
    ADDRESS2 VARCHAR(50),
    CITY VARCHAR(30)
)
"""

    private static final String VALID_CHANGELOG_TABLE_EXISTS_CASE = """
--liquibase formatted sql

--property name:idProp value:1
--property name:authorProp value:nvoxland
--property nAmE:tableNameProp value:table1
--property name:runwith value: sqlplus


--changeset \${authorProp}:\${idProp}
select * from \${tableNameProp};


--changeset "n voxland":"change 2" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

--changeset "n voxland":"change 3" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
--precondition-table-exists table:table1 schema:12345
create table table2 (
    id int primary key
);
""".trim()

    private static final String INVALID_CHANGELOG_TABLE_EXISTS_MISSING_TABLE_NAME = """
--liquibase formatted sql

--property name:idProp value:1
--property name:authorProp value:nvoxland
--property nAmE:tableNameProp value:table1
--property name:runwith value: sqlplus


--changeset \${authorProp}:\${idProp}
select * from \${tableNameProp};


--changeset "n voxland":"change 2" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

--changeset "n voxland":"change 3" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
--precondition-table-exists
create table table2 (
    id int primary key
);
""".trim()

    private static final String VALID_CHANGELOG_VIEW_EXISTS_CASE = """
--liquibase formatted sql

--property name:idProp value:1
--property name:authorProp value:nvoxland
--property nAmE:tableNameProp value:table1
--property name:runwith value: sqlplus


--changeset \${authorProp}:\${idProp}
select * from \${tableNameProp};


--changeset "n voxland":"change 2" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

--changeset "n voxland":"change 3" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
--precondition-view-exists view:view1 schema:12345'
create table table1 (
    id int primary key
);
""".trim()

    private static final String INVALID_CHANGELOG_VIEW_EXISTS_MISSING_VIEW_NAME = """
--liquibase formatted sql

--property name:idProp value:1
--property name:authorProp value:nvoxland
--property nAmE:tableNameProp value:table1
--property name:runwith value: sqlplus


--changeset \${authorProp}:\${idProp}
select * from \${tableNameProp};


--changeset "n voxland":"change 2" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

--changeset "n voxland":"change 3" (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true contextFilter:y dbms:mysql runInTransaction:false failOnError:false)
--precondition-view-exists
create table table1 (
    id int primary key
);
""".trim()

    // Construct at runtime to prevent Groovy compiler from stripping the invalid character on Windows/non-UTF-8 locales
    // Using \u0000 (null byte) instead of \uFFFD since it reliably triggers lexical errors across all platforms
    private static final String INVALID_CHANGELOG_WITH_LEXICAL_ERROR = [
        "-- liquibase formatted sql",
        "",
        "-- changeset postgres:1",
        "CREATE TABLE public.PersonsMe (",
        "    PersonID int,",
        "    LastName varchar(255),",
        "    FirstName varchar(255),",
        "    Address varchar(255),",
        "    City varchar(255)",
        ");",
        "",
        "-- changeset postgres:2",
        "CREATE TABLE public.Persons (",
        "    PersonID int" + "\u0000",
        "    LastName varchar(255),",
        "    FirstName varchar(255),",
        "    Address varchar(255),",
        "    City varchar(255)",
        ");"
    ].join("\n")

    private static final String INVALID_CHANGELOG_WITH_DUPLICATE_HEADERS =
"""
--liquibase formatted sql

--changeset bharath.javaji1:1-PPgrant labels:CDW-394266   contextFilter:PP
--comment GMDR - Cleanup of Talend Metrics
--rollback GRANT `roles/bigquery.dataViewer` ON VIEW IDW_ACQ_REPORTS.CAMP_ENCLSR_1 TO "group:app_gcp_cdwp_idw_0375_uir@schwab.com";

--liquibase formatted sql
--changeset bharath.javaji1:1-PRODgrant labels:CDW-394266   contextFilter:PRD
--comment GMDR - Cleanup of Talend Metrics
--rollback GRANT `roles/bigquery.dataViewer` ON VIEW IDW_ACQ_REPORTS.CAMP_ENCLSR_1 TO "group:app_gcp_cdwp_idw_0374_pir@schwab.com";
"""

    private static final String CHANGESET_WITH_NO_SQL =
            """
--liquibase formatted sql

--changeset bharath.javaji1:1-PPgrant labels:CDW-394266   contextFilter:PP
--comment GMDR - Cleanup of Talend Metrics
--rollback GRANT `roles/bigquery.dataViewer` ON VIEW IDW_ACQ_REPORTS.CAMP_ENCLSR_1 TO "group:app_gcp_cdwp_idw_0375_uir@schwab.com";

--changeset bharath.javaji1:1-PRODgrant labels:CDW-394266   contextFilter:PRD
--comment GMDR - Cleanup of Talend Metrics
--rollback GRANT `roles/bigquery.dataViewer` ON VIEW IDW_ACQ_REPORTS.CAMP_ENCLSR_1 TO "group:app_gcp_cdwp_idw_0374_pir@schwab.com";
"""

    def supports() throws Exception {
        expect:
        assert new MockFormattedSqlChangeLogParser(VALID_CHANGELOG).supports("asdf.sql", new JUnitResourceAccessor())
        assert !new MockFormattedSqlChangeLogParser(INVALID_CHANGELOG).supports("asdf.sql", new JUnitResourceAccessor())
        assert new MockFormattedSqlChangeLogParser(VALID_CHANGELOG).supports("asdf.SQL", new JUnitResourceAccessor())
        assert new MockFormattedSqlChangeLogParser(VALID_ALL_CAPS_CHANGELOG).supports("BLAH.SQL", new JUnitResourceAccessor())
    }

    def invalidChangesetID() throws Exception {
        when:
        new MockFormattedSqlChangeLogParser(INVALID_CHANGELOG_INVALID_PRECONDITION).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())
        then:
        thrown(ChangeLogParseException)
    }

    def duplicateHeaderLines() throws Exception {
        when:
        def bufferedLog = new BufferedLogService()
        Scope.child(Scope.Attr.logService.name(), bufferedLog, () -> {
            new MockFormattedSqlChangeLogParser(INVALID_CHANGELOG_WITH_DUPLICATE_HEADERS).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())
        })
        then:
        noExceptionThrown()
        bufferedLog.getLogAsString(Level.INFO).contains("An additional formatted SQL header line was discovered for changeset asdf.sql::1-PPgrant::bharath.javaji1 and will be treated as a comment")
    }

    def changeSetWithNoSQLFound() throws Exception {
        when:
        new MockFormattedSqlChangeLogParser(CHANGESET_WITH_NO_SQL).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())
        then:
        thrown(ChangeLogParseException.class)
    }

    def invalidPrecondition() throws Exception {
        when:
        new MockFormattedSqlChangeLogParser(INVALID_CHANGESET_ID).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())
        then:
        thrown(ChangeLogParseException)
    }

    def invalidPreconditionPattern() throws Exception {
        when:
        new MockFormattedSqlChangeLogParser(INVALID_CHANGELOG_INVALID_PRECONDITION_PATTERN).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())
        then:
        def e = thrown(ChangeLogParseException)
        assert e != null
        assert e instanceof ChangeLogParseException
        assert e.getMessage().toLowerCase().contains("--precondition-sql-check")
        assert e.getMessage().contains("Unexpected formatting in formatted changelog 'asdf.sql' at line 4.")
    }

    def invalidWithLexicalError() throws Exception {
        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(INVALID_CHANGELOG_WITH_LEXICAL_ERROR).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())
        def change = changeLog.getChangeSets().get(1).getChanges().get(0)
        Map<String, Object> scopeValues = new HashMap<>();
        scopeValues.put(ChangeSet.CHANGE_KEY, change);
        Scope.child(scopeValues, new Scope.ScopedRunner() {
            @Override
            void run() throws Exception {
                change.generateStatements(new MockDatabase())
            }
        })

        then:
        def e = thrown(UnexpectedLiquibaseException.class)
        assert e.getMessage().contains("asdf.sql::2::postgres (issue at line 14 of lines 13-19)")
    }

    def parse() throws Exception {
        expect:
        ChangeLogParameters params = new ChangeLogParameters()
        params.set("tablename", "table4")
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(VALID_CHANGELOG).parse("asdf.sql", params, new JUnitResourceAccessor())

        changeLog.getLogicalFilePath() == "asdf.sql"

        changeLog.getChangeSets().size() == 26

        changeLog.getChangeSets().get(0).getAuthor() == "nvoxland"
        changeLog.getChangeSets().get(0).getId() == "1"
        changeLog.getChangeSets().get(0).getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getSql() == "select * from table1;"
        ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getEndDelimiter() == null
        assert ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).isSplitStatements()
        assert ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).isStripComments()
        assert !changeLog.getChangeSets().get(0).isAlwaysRun()
        assert !changeLog.getChangeSets().get(0).isRunOnChange()
        assert changeLog.getChangeSets().get(0).isRunInTransaction()
        assert changeLog.getChangeSets().get(0).getContextFilter().isEmpty()
        changeLog.getChangeSets().get(0).getDbmsSet() == null


        changeLog.getChangeSets().get(1).getAuthor() == "n voxland"
        changeLog.getChangeSets().get(1).getId() == "change 2"
        changeLog.getChangeSets().get(1).getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).getSql().replace("\r\n", "\n") == "create table table1 (\n    id int primary key\n);"
        ((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).getEndDelimiter() == "X"
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isSplitStatements()
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isStripComments()
        ((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).getEndDelimiter() == "X"
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isSplitStatements()
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isStripComments()
        assert changeLog.getChangeSets().get(1).isAlwaysRun()
        assert changeLog.getChangeSets().get(1).isRunOnChange()
        assert !changeLog.getChangeSets().get(1).isRunInTransaction()
        changeLog.getChangeSets().get(1).getContextFilter().toString() == "y"
        StringUtil.join(changeLog.getChangeSets().get(1).getDbmsSet(), ",") == "mysql"
        changeLog.getChangeSets().get(1).rollback.changes.size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(1).rollback.changes[0]).getSql().replace("\r\n", "\n") == "delete from table1;\ndrop table table1;"


        changeLog.getChangeSets().get(2).getAuthor() == "nvoxland"
        changeLog.getChangeSets().get(2).getId() == "3"
        changeLog.getChangeSets().get(2).getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(2).getChanges().get(0)).getSql().replace("\r\n", "\n") == "create table table2 (\n    id int primary key\n);\ncreate table table3 (\n    id int primary key\n);"
        ((RawSQLChange) changeLog.getChangeSets().get(2).getChanges().get(0)).getEndDelimiter() == null
        assert ((RawSQLChange) changeLog.getChangeSets().get(2).getChanges().get(0)).isSplitStatements()
        assert ((RawSQLChange) changeLog.getChangeSets().get(2).getChanges().get(0)).isStripComments()
        changeLog.getChangeSets().get(2).rollback.changes.size() == 1
        assert changeLog.getChangeSets().get(2).rollback.changes[0] instanceof RawSQLChange
        ((RawSQLChange) changeLog.getChangeSets().get(2).rollback.changes[0]).getSql() == "drop table table2;"

        changeLog.getChangeSets().get(3).getAuthor() == "alwyn"
        changeLog.getChangeSets().get(3).getId() == "4"
        changeLog.getChangeSets().get(3).rollback.changes.size() == 1
        assert changeLog.getChangeSets().get(3).rollback.changes[0] instanceof EmptyChange

        changeLog.getChangeSets().get(4).getAuthor() == "nvoxland"
        changeLog.getChangeSets().get(4).getId() == "5"
        changeLog.getChangeSets().get(4).rollback.changes.size() == 1
        assert changeLog.getChangeSets().get(4).rollback.changes[0] instanceof EmptyChange

        changeLog.getChangeSets().get(5).getAuthor() == "paikens"
        changeLog.getChangeSets().get(5).getId() == "6"
        changeLog.getChangeSets().get(5).getChanges().size() == 1
        assert changeLog.getChangeSets().get(5).getChanges().get(0) instanceof RawSQLChange
        ((RawSQLChange) changeLog.getChangeSets().get(5).getChanges().get(0)).getSql().replace("\r\n", "\n") == "create table table4 (\n    id int primary key\n);"
        changeLog.getChangeSets().get(5).rollback.changes.size() == 1
        assert changeLog.getChangeSets().get(5).rollback.changes[0] instanceof RawSQLChange
        ((RawSQLChange) changeLog.getChangeSets().get(5).rollback.changes[0]).getSql() == "drop table table4;"

        changeLog.getChangeSets().get(6).getAuthor() == "mysql"
        changeLog.getChangeSets().get(6).getId() == "1"
        changeLog.getChangeSets().get(6).getChanges().size() == 1
        assert changeLog.getChangeSets().get(6).getChanges().get(0) instanceof RawSQLChange
        ((RawSQLChange) changeLog.getChangeSets().get(6).getChanges().get(0)).getSql().replace("\r\n", "\n") == "create table mysql_boo (\n    id int primary key\n);"
        changeLog.getChangeSets().get(6).rollback.changes.size() == 1
        assert changeLog.getChangeSets().get(6).rollback.changes[0] instanceof RawSQLChange
        ((RawSQLChange) changeLog.getChangeSets().get(6).rollback.changes[0]).getSql() == "drop table mysql_boo;"

        changeLog.getChangeSets().get(7).getAuthor() == "multicontext"
        changeLog.getChangeSets().get(7).getId() == "1"
        changeLog.getChangeSets().get(7).getChanges().size() == 1
        assert changeLog.getChangeSets().get(7).getChanges().get(0) instanceof RawSQLChange
        ((RawSQLChange) changeLog.getChangeSets().get(7).getChanges().get(0)).getSql() == "select 1;"
        changeLog.getChangeSets().get(7).rollback.changes.size() == 0
        assert changeLog.getChangeSets().get(7).getContextFilter().toString().contains("first")
        assert changeLog.getChangeSets().get(7).getContextFilter().toString().contains("second")
        assert changeLog.getChangeSets().get(7).getContextFilter().toString().contains("third")

        changeLog.getChangeSets().get(10).getRunWith() == "sqlplus"
        changeLog.getChangeSets().get(10).getRunWithSpoolFile() == "out.spool"

        ChangeSet cs = changeLog.getChangeSets().get(8)
        cs.getAuthor() == "bboisvert"
        cs.getId() == "with_preconditions"
        PreconditionContainer pc = cs.getPreconditions()
        pc != null
        pc.getOnFail() == PreconditionContainer.FailOption.MARK_RAN
        pc.getOnError() == PreconditionContainer.ErrorOption.HALT
        pc.getOnSqlOutput() == PreconditionContainer.OnSqlOutputOption.FAIL
        pc.getNestedPreconditions().size() == 2
        assert pc.getNestedPreconditions().get(0) instanceof SqlPrecondition
        SqlPrecondition p0 = (SqlPrecondition) pc.getNestedPreconditions().get(0)
        p0.getExpectedResult() == "0 table(s)"
        p0.getSql() == "select count(*) || ' table(s)' from information_schema.tables where table_name = 'my_table'"
        assert pc.getNestedPreconditions().get(1) instanceof SqlPrecondition
        SqlPrecondition p1 = (SqlPrecondition) pc.getNestedPreconditions().get(1)
        p1.getExpectedResult() == "0"
        p1.getSql() == "select count(*) from information_schema.columns where table_name = 'my_table' and column_name = 'id'"
        cs.getChanges().size() == 1
        assert cs.getChanges().get(0) instanceof RawSQLChange
        ((RawSQLChange) cs.getChanges().get(0)).getSql().replace("\r\n", "\n") == "create table my_table (\n    id int primary key\n);"
        cs.rollback.changes.size() == 1
        assert cs.rollback.changes[0] instanceof RawSQLChange
        ((RawSQLChange) cs.rollback.changes[0]).getSql() == "drop table my_table;"

        changeLog.getChangeSets().get(9).getContextFilter().toString() == "a or b"

        changeLog.getChangeSets().get(11).getId().equalsIgnoreCase("CREATE_PROCEDURE_[dbo].[CustOrderHist1]")

        changeLog.getChangeSets().get(15).getId().equalsIgnoreCase("{the_user-1}")

        changeLog.getChangeSets().get(16).getId().equalsIgnoreCase("{the_user?1}")

        changeLog.getChangeSets().get(17).getId().equalsIgnoreCase("{(the_user?1)}")

        changeLog.getChangeSets().get(18).getId().equalsIgnoreCase("{^the_user\\1}")

        changeLog.getChangeSets().get(19).getId().equalsIgnoreCase("<the_user>")

        changeLog.getChangeSets().get(20).getId().equalsIgnoreCase("+the_user+")

        changeLog.getChangeSets().get(21).getContextFilter().toString() == "oldstyle"

        changeLog.getChangeSets().get(22).getChanges().size() == 1

        changeLog.getChangeSets().get(23).getRollback().getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(23).getRollback().getChanges().get(0)).getSql().startsWith("create table test_table (")

        changeLog.getChangeSets().get(24).getRollback().getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(24).getRollback().getChanges().get(0)).getSql().startsWith("create table test_table (")
    }

    def parseWithSpaces() throws Exception {
        expect:
        ChangeLogParameters params = new ChangeLogParameters()
        params.set("tablename", "table4")
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(VALID_CHANGELOG_WITH_LEAD_SPACES).parse("asdf.sql", params, new JUnitResourceAccessor())

        changeLog.getLogicalFilePath() == "asdf.sql"

        changeLog.getChangeSets().size() == 2

        changeLog.getChangeSets().get(0).getAuthor() == "nvoxland"
        changeLog.getChangeSets().get(0).getId() == "1"
        changeLog.getChangeSets().get(0).getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getSql() == "select * from table1;"
        ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getEndDelimiter() == null
        assert ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).isSplitStatements()
        assert ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).isStripComments()
        assert !changeLog.getChangeSets().get(0).isAlwaysRun()
        assert !changeLog.getChangeSets().get(0).isRunOnChange()
        assert changeLog.getChangeSets().get(0).isRunInTransaction()
        assert changeLog.getChangeSets().get(0).getContextFilter().isEmpty()
        changeLog.getChangeSets().get(0).getDbmsSet() == null


        changeLog.getChangeSets().get(1).getAuthor() == "n voxland"
        changeLog.getChangeSets().get(1).getId() == "change 2"
        changeLog.getChangeSets().get(1).getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).getSql().replace("\r\n", "\n") == "create table table1 (\n    id int primary key\n);"
        ((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).getEndDelimiter() == "X"
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isSplitStatements()
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isStripComments()
        ((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).getEndDelimiter() == "X"
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isSplitStatements()
        assert !((RawSQLChange) changeLog.getChangeSets().get(1).getChanges().get(0)).isStripComments()
        assert changeLog.getChangeSets().get(1).isAlwaysRun()
        assert changeLog.getChangeSets().get(1).isRunOnChange()
        assert !changeLog.getChangeSets().get(1).isRunInTransaction()
        changeLog.getChangeSets().get(1).getContextFilter().toString() == "y"
        StringUtil.join(changeLog.getChangeSets().get(1).getDbmsSet(), ",") == "mysql"
        changeLog.getChangeSets().get(1).rollback.changes.size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(1).rollback.changes[0]).getSql().replace("\r\n", "\n") == "delete from table1;\ndrop table table1;"

    }

    def parseIgnoreProperty() throws Exception {
        expect:
        ChangeLogParameters params = new ChangeLogParameters()
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(VALID_CHANGELOG_WITH_IGNORE_PROP).parse("asdf.sql", params, new JUnitResourceAccessor())

        changeLog.getChangeSets().get(0).getAuthor() == "sk"
        changeLog.getChangeSets().get(0).getId() == "1"
        assert changeLog.getChangeSets().get(0).isIgnore()
    }

    def "parse changeset with colon in ID"() throws Exception {
        when:
        String changeLogWithOneGoodOneBad = "   \n\n" +
                "--liquibase formatted sql\n\n" +
                "--changeset SteveZ:\"ID:1\" labels:onlytest\n" +
                "CREATE TABLE contacts (" +
                "id int," +
                "firstname VARCHAR(255)," +
                "lastname VARCHAR(255))" +
                ");\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOneGoodOneBad).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        ChangeSet changeSet = changeLog.getChangeSets().get(0)
        assert changeSet.getAuthor() == "SteveZ"
        assert changeSet.getId() == "ID:1"
    }

    def "parse changeset with invalid changeset attributes"() throws Exception {
        when:
        String changeLogWithInvalidChangeSetAttributes =
                "--liquibase formatted sql\n\n" +
                "--changeset SteveZ: labels:onlytest\n" +
                "CREATE TABLE contacts (" +
                "id int," +
                "firstname VARCHAR(255)," +
                "lastname VARCHAR(255))" +
                ");\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithInvalidChangeSetAttributes).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        assert e
        assert e.getMessage().contains("Unexpected formatting in formatted changelog 'asdf.sql' at line 3.")
    }

    def "parse changeset with 'onSqlOutput' precondition set"() throws Exception {
        when:
        final String changeLogWithOnSqlOutputPrecondition = "--liquibase formatted sql\n" +
                "--changeset test1:test1\n" +
                "--preconditions onFail:HALT onSqlOutput:TEST\n" +
                "--precondition-sql-check expectedResult:1 select count(*) from dual where 1=2;\n" +
                "create table pctest2 (id number);"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOnSqlOutputPrecondition).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        assert changeLog.getPreconditions().getOnSqlOutput() == PreconditionContainer.OnSqlOutputOption.TEST
    }

    def "parse quoted precondition messages"() throws Exception {
        given:
        String changeLogWithPreconditionMessages = "--liquibase formatted sql\n" +
                "--changeset test:test\n" +
                "--preconditions onFail:HALT " +
                "onFailMessage:\"Application 'value' not found. Skipping insertion.\" " +
                "onError:HALT onErrorMessage:\"Unable to verify application.\"\n" +
                "--precondition-sql-check expectedResult:1 select count(*) from application;\n" +
                "select 1;\n"

        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithPreconditionMessages)
                .parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        PreconditionContainer preconditions = changeLog.getChangeSets().first().getPreconditions()
        preconditions.getOnFail() == PreconditionContainer.FailOption.HALT
        preconditions.getOnFailMessage() == "Application 'value' not found. Skipping insertion."
        preconditions.getOnError() == PreconditionContainer.ErrorOption.HALT
        preconditions.getOnErrorMessage() == "Unable to verify application."
    }

    def "leave precondition messages unset when not specified"() throws Exception {
        given:
        String changeLogWithoutPreconditionMessages = "--liquibase formatted sql\n" +
                "--changeset test:test\n" +
                "--preconditions onFail:HALT onError:HALT\n" +
                "select 1;\n"

        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithoutPreconditionMessages)
                .parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        PreconditionContainer preconditions = changeLog.getChangeSets().first().getPreconditions()
        preconditions.getOnFailMessage() == null
        preconditions.getOnErrorMessage() == null
    }

    def "parse precondition message with onSqlOutput"() throws Exception {
        given:
        String changeLogWithMessageAndOnSqlOutput = "--liquibase formatted sql\n" +
                "--changeset test:test\n" +
                "--preconditions onFail:HALT onFailMessage:\"Application missing.\" onSqlOutput:TEST\n" +
                "select 1;\n"

        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithMessageAndOnSqlOutput)
                .parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        PreconditionContainer preconditions = changeLog.getChangeSets().first().getPreconditions()
        preconditions.getOnFailMessage() == "Application missing."
        preconditions.getOnSqlOutput() == PreconditionContainer.OnSqlOutputOption.TEST
    }

    def "do not parse message attribute names from inside quoted messages"() throws Exception {
        given:
        String changeLogWithAttributeNamesInMessages = "--liquibase formatted sql\n" +
                "--changeset test:test\n" +
                "--preconditions onErrorMessage:\"No onFailMessage:configured.\" " +
                "onFailMessage:\"First onFailMessage:second.\"\n" +
                "select 1;\n"

        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithAttributeNamesInMessages)
                .parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        PreconditionContainer preconditions = changeLog.getChangeSets().first().getPreconditions()
        preconditions.getOnFailMessage() == "First onFailMessage:second."
        preconditions.getOnErrorMessage() == "No onFailMessage:configured."
    }

    def "parse unquoted message attributes containing apostrophes"() throws Exception {
        given:
        String changeLogWithUnquotedMessages = "--liquibase formatted sql\n" +
                "--changeset test:test\n" +
                "--preconditions onErrorMessage:can't-connect onFailMessage:plain\n" +
                "select 1;\n"

        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithUnquotedMessages)
                .parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        PreconditionContainer preconditions = changeLog.getChangeSets().first().getPreconditions()
        preconditions.getOnFailMessage() == "plain"
        preconditions.getOnErrorMessage() == "can't-connect"
    }

    def "parse error when changeset with both 'onSqlOutput' and 'onUpdateSql' preconditions set"() throws Exception {
        when:
        final String changeLogWithOnSqlOutputPrecondition = "--liquibase formatted sql\n" +
                "--changeset test1:test1\n" +
                "--preconditions onFail:HALT onUpdateSQL:TEST onSqlOutput:TEST\n" +
                "--precondition-sql-check expectedResult:1 select count(*) from dual where 1=2;\n" +
                "create table pctest2 (id number);"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOnSqlOutputPrecondition).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        thrown(IllegalArgumentException.class)
    }

    def "parse changeset with one good one bad"() throws Exception {
        when:
        String changeLogWithOneGoodOneBad = "   \n\n" +
                "--liquibase formatted sql\n\n" +
                "--changeset SteveZ:45555-createtablecontacts labels:onlytest\n" +
                "CREATE TABLE contacts (" +
                "id int," +
                "firstname VARCHAR(255)," +
                "lastname VARCHAR(255))" +
                ");\n" +
                "--changeset Steve\n" +
                "create table test (id int);\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOneGoodOneBad).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        thrown(ChangeLogParseException)
    }

    def "parse changeset with only author"() throws Exception {
        when:
        String changeLogWithOnlyAuthor= "   \n\n" +
                "--liquibase formatted sql\n\n" +
                "--changeset Steve\n" +
                "create table test (id int);\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOnlyAuthor).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        assert e
    }

    def parse_startsWithSpace() throws Exception {
        when:
        String changeLogWithSpace = "   \n\n" +
                "--liquibase formatted sql\n\n" +
                "--changeset John Doe:12345\n" +
                "create table test (id int);\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithSpace).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 1
        changeLog.getChangeSets().get(0).getAuthor() == "John Doe"
        changeLog.getChangeSets().get(0).getId() == "12345"
    }

    def parse_authorWithSpace() throws Exception {
        when:
        String changeLogWithSpace = "--liquibase formatted sql\n\n" +
                "--changeset John Doe:12345\n" +
                "create table test (id int);\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithSpace).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 1
        changeLog.getChangeSets().get(0).getAuthor() == "John Doe"
        changeLog.getChangeSets().get(0).getId() == "12345"

    }

    def parse_changeSetWithOneDash() throws Exception {
        when:
        String changeLogWithOneDash = "--liquibase formatted sql\n\n" +
                "-changeset John Doe:12345\n" +
                "create table test (id int);\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOneDash).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        thrown(ChangeLogParseException)
    }

    def parse_rollbackWithOneDash() throws Exception {
        when:
        String changeLogWithOneDash =
                "--liquibase formatted sql\n\n" +
                "--changeset John Doe:12345\n" +
                "create table test (id int);\n" +
                "-rollback drop table test;\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOneDash).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        assert e instanceof ChangeLogParseException
        assert e.getMessage().toLowerCase().contains("--rollback <rollback sql>")
    }

    def parse_propertykWithOneDash() throws Exception {
        when:
        String changeLogWithOneDash =
                "--liquibase formatted sql\n\n" +
                "-property name=foo value=bar\n" +
                "--changeset John Doe:12345\n" +
                "create table test (id int);\n" +
                "-rollback drop table test;\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithOneDash).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        assert e instanceof ChangeLogParseException
        assert e.getMessage().toLowerCase().contains("-property name")
    }

    def "parse strings that contain keywords not at the beginning"() throws Exception {
        when:
        def changeLog = new MockFormattedSqlChangeLogParser("""
--liquibase formatted sql

--changeset example:1
not a property here
- not a property here
-- not a property here
not a changeset here
- not a changeset here
-- not a changeset here
not a rollback here
- not a rollback here
-- not a rollback here
not a precondition here
- not a precondition here
-- not a precondition here
not a comment here
- not a comment here
-- not a comment here
not validCheckSum here
- not validCheckSum here
-- not validCheckSum here
not ignoreLines here
- not ignoreLines here
-- not ignoreLines here
""".trim()).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        StringUtil.standardizeLineEndings(((RawSQLChange) changeLog.getChangeSets()[0].getChanges()[0]).getSql().trim()) == StringUtil.standardizeLineEndings("""
not a property here
- not a property here
-- not a property here
not a changeset here
- not a changeset here
-- not a changeset here
not a rollback here
- not a rollback here
-- not a rollback here
not a precondition here
- not a precondition here
-- not a precondition here
not a comment here
- not a comment here
-- not a comment here
not validCheckSum here
- not validCheckSum here
-- not validCheckSum here
not ignoreLines here
- not ignoreLines here
-- not ignoreLines here
""".trim())
    }

    def parse_withComment() throws Exception {
        when:
        String changeLogWithComment = "--liquibase formatted sql\n\n" +
                "--changeset JohnDoe:12345\n" +
                "--comment: This is a test comment\n" +
                "create table test (id int);\n"

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithComment).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 1
        changeLog.getChangeSets().get(0).getAuthor() == "JohnDoe"
        changeLog.getChangeSets().get(0).getId() == "12345"
        changeLog.getChangeSets().get(0).getComments() == "This is a test comment"
    }

    def parse_withCommentThatDoesNotMatch() {
        when:
        String changeLogWithComment = "--liquibase formatted sql\n\n" +
                "--changeset JohnDoe:12345\n" +
                "-comment: This is a test comment\n" +
                "create table test (id int);\n"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithComment).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        thrown(ChangeLogParseException)
    }

    def parse_withCommentThatUsesPlural() {
        when:
        String changeLogWithComment = "--liquibase formatted sql\n\n" +
                "--changeset JohnDoe:12345\n" +
                "--comments: This is a test comment\n" +
                "create table test (id int);\n"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithComment).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        thrown(ChangeLogParseException)
    }

    @Unroll
    def "parse allows '#commentLine' inside a multi-line comment"() {
        when:
        String changeLogWithMultiLineComment = """--liquibase formatted sql

--changeset views:VW_DIM stripComments:false runOnChange:true
CREATE OR REPLACE VIEW VW_DIM
/*******************************************************************
-- View name: VW_DIM
-- Purpose :
${commentLine}
-- Revision history :
*******************************************************************/
AS (SELECT 1 AS ID);
"""
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithMultiLineComment).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 1
        changeLog.getChangeSets().get(0).getComments() == null
        String sql = ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getSql()
        sql.contains(commentLine.trim())
        sql.contains("AS (SELECT 1 AS ID)")

        where:
        commentLine << [
                "-- Comments :",
                "-- Comments on this view",
                "--comments: initial version",
                "- Comment: initial version",
                "-- Comments : it's the last line */ /* and another one"
        ]
    }

    @Unroll
    def "parse still rejects '--comments' when #description"() {
        when:
        String changeLogWithPluralComment = """--liquibase formatted sql

--changeset JohnDoe:12345
${precedingSql}
--comments: This is a test comment
create table test (id int);
"""
        new MockFormattedSqlChangeLogParser(changeLogWithPluralComment).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("--comment <comment>")

        where:
        description                                         | precedingSql
        "the multi-line comment is closed on the same line" | "/* closed */"
        "the multi-line comment is closed on another line"  | "/* first\nsecond */"
        "the comment start is in a string literal"          | "insert into files values ('/*');"
        "the comment start is in a quoted identifier"       | 'create table "/*" (id int);'
        "the comment start is in a bracketed identifier"    | "create table [/*] (id int);"
        "the comment start is in a backtick identifier"     | "create table `/*` (id int);"
        "the comment start is in a single line comment"     | "-- matches /tmp/*"
        "the single line comment has a Unicode separator"   | "-- matches\u2028/*"
    }

    @Unroll
    def "parse finds the multi-line comment after #description"() {
        when:
        String changeLogWithMultiLineComment = "--liquibase formatted sql\n\n--changeset JohnDoe:12345 stripComments:false\n" + sql
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithMultiLineComment).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getSql().contains("-- Comments : text")

        where:
        description                 | sql
        "an array element"          | "SELECT ARRAY[1, /* ]\n-- Comments : text\n*/ 2];\n"
        "a backslash-escaped quote" | "INSERT INTO notes VALUES ('it\\'s');\n/*\n-- Comments : text\n*/\n"
        "a dollar-quoted string"    | 'SELECT $$it\'s$$;\n/*\n-- Comments : text\n*/\n'
    }

    def parse_withWithCommentOutsideChangeSet() {
        when:
        String changeLogWithComment = "--liquibase formatted sql\n\n" +
                "--comment: This is my comment" +
                "--changeset erz:2-create-multiple-tables splitStatements:true endDelimiter:;\n" +
                "create table tbl_dat7721b ( ID int not null, FNAME varchar(100) not null);\n" +
                "create table tbl_dat7721c ( ID int not null, FNAME varchar(100) not null);\n" +
                "create table tbl_dat7721d ( ID int not null, FNAME varchar(100) not null);\n" +
                "--ignore:1\n" +
                "foo\n" +
                "create table tbl_dat7721e ( ID int not null, FNAME varchar(100) not null);\n"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithComment).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        assert e : "ChangeLogParseException should be thrown"
        assert e.getMessage().contains("do not allow comment lines outside of changesets")
    }

    def parse_withWithIgnoreNotIgnoreLines() {
        when:
        String changeLogString = "--liquibase formatted sql\n\n" +
                "--changeset erz:2-create-multiple-tables splitStatements:true endDelimiter:;\n" +
                "create table tbl_dat7721b ( ID int not null, FNAME varchar(100) not null);\n" +
                "create table tbl_dat7721c ( ID int not null, FNAME varchar(100) not null);\n" +
                "create table tbl_dat7721d ( ID int not null, FNAME varchar(100) not null);\n" +
                "--ignore:1\n" +
                "foo\n" +
                "create table tbl_dat7721e ( ID int not null, FNAME varchar(100) not null);\n"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogString).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        assert e : "ChangeLogParseException should be thrown"
        assert e.getMessage().contains("--ignoreLines:<count|start>")
    }

    def parse_withWithIgnoreLinesEndOneDash() {
        when:
        String changeLogString = "--liquibase formatted sql\n\n" +
                "--changeset erz:2-create-multiple-tables splitStatements:true endDelimiter:;\n" +
                "create table tbl_dat7721b ( ID int not null, FNAME varchar(100) not null);\n" +
                "create table tbl_dat7721c ( ID int not null, FNAME varchar(100) not null);\n" +
                "create table tbl_dat7721d ( ID int not null, FNAME varchar(100) not null);\n" +
                "--ignoreLines:start\n" +
                "foo\n" +
                "-ignoreLines:end\n" +
                "create table tbl_dat7721e ( ID int not null, FNAME varchar(100) not null);\n"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogString).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        assert e : "ChangeLogParseException should be thrown"
        assert e.getMessage().contains("--ignoreLines:end")
    }

    @Unroll
    def parse_multipleDbms() throws Exception {
        when:
        def changeLog = new MockFormattedSqlChangeLogParser(changelog).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())
        def dbmsSet = changeLog.getChangeSets().get(0).getDbmsSet()

        then:
        if (expected == null) {
            assert dbmsSet == null
            return
        }

        that dbmsSet, Matchers.containsInAnyOrder(expected.toArray())

        where:
        changelog                                                                                               | expected
        "--liquibase formatted sql\n\n--changeset John Doe:12345 dbms:db2,db2i\ncreate table test (id int);\n"  | ["db2", "db2i"]
        "--liquibase formatted sql\n\n--changeset John Doe:12345 dbms:db2, db2i\ncreate table test (id int);\n" | ["db2"]
        "--liquibase formatted sql\n\n--changeset John Doe:12345 dbms:db2,\ncreate table test (id int);\n"      | ["db2"]
        "--liquibase formatted sql\n\n--changeset John Doe:12345 dbms:,db2,\ncreate table test (id int);\n"     | null
    }

    def parse_withEndDelimiter() throws Exception {
        expect:
        ChangeLogParameters params = new ChangeLogParameters()
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(END_DELIMITER_CHANGELOG).parse("asdf.sql", params, new JUnitResourceAccessor())

        changeLog.getLogicalFilePath() == "asdf.sql"
        changeLog.getChangeSets().size() == 1
        changeLog.getChangeSets().get(0).getChanges().size() == 1
        AbstractSQLChange sqlChange = (AbstractSQLChange)changeLog.getChangeSets().get(0).getChanges().get(0)
        sqlChange.getEndDelimiter() == "/"
        def statements = changeLog.getChangeSets().get(0).getChanges().get(0).generateStatements(new MockDatabase())
        statements*.toString() == [
                "CREATE OR REPLACE PROCEDURE any_procedure_name is\nBEGIN\n" +
                "    DBMS_MVIEW.REFRESH('LEAD_INST_FOS_MV', method => '?', atomic_refresh => FALSE, out_of_place => true);\n" +
                "END reany_procedure_name;",
                "grant \n    execute on any_procedure_name to ANY_USER1",
                "grant execute on any_procedure_name to ANY_USER2",
                "grant execute on any_procedure_name to ANY_USER3",
        ]

        ChangeLogParameters rollbackParams = new ChangeLogParameters()
        DatabaseChangeLog rollbackChangelog =
                new MockFormattedSqlChangeLogParser(ANOTHER_END_DELIMITER_CHANGELOG).parse("asdf.sql", rollbackParams, new JUnitResourceAccessor())
        AbstractSQLChange rollbackSqlChange =
                (AbstractSQLChange)rollbackChangelog.getChangeSets().get(0).getRollback().getChanges().get(0)
        rollbackSqlChange.getEndDelimiter() == ";"
    }

    @Unroll("#featureName: #example")
    def "example file"() {
        when:
        def changeLog = new MockFormattedSqlChangeLogParser(example).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        ((RawSQLChange) changeLog.changeSets[0].changes[0]).sql.replace("\r\n", "\n") == expected
        changeLog.changeSets[0].author == "John Doe"
        changeLog.changeSets[0].id == "12345"

        where:
        example                                                                                                       | expected
        "--liquibase formatted sql\n--changeset John Doe:12345\nCREATE PROC TEST\nAnother Line\nEND MY PROC;\n/"      | "CREATE PROC TEST\nAnother Line\nEND MY PROC;\n/"
    }

    def parse_withAllCaps() {
        when:
        def changeLog = new MockFormattedSqlChangeLogParser(VALID_ALL_CAPS_CHANGELOG).parse("ALL_CAPS.SQL", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 2
    }

    @Unroll
    def parse_MultiLineRollback() throws Exception {
        when:
        String changeLogWithMultiLineRollback = """                
--liquibase formatted sql

--changeset eK:12345 (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true context:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

/* liquibase rollback
 delete from table1;
 drop table table1;
*/
               """.trim()

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithMultiLineRollback).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 1
        changeLog.getChangeSets().get(0).getAuthor() == "eK"
        changeLog.getChangeSets().get(0).getId() == "12345"
        changeLog.getChangeSets().get(0).getRollback().getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(0).getRollback().getChanges().get(0)).getSql() == "delete from table1; drop table table1;"
    }

    @Unroll
    def parse_MultiLineRollbackInBetween() throws Exception {
        when:
        String changeLogWithMultiLineRollback = """                
--liquibase formatted sql

--changeset eK:12345 (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true context:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

--rollback delete from table1;
--rollback drop table table1;

--changeset eK:12346 (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true context:y dbms:mysql runInTransaction:false failOnError:false)
create table table2 (
    id int primary key
);

/* liquibase rollback
 delete from table2;
 drop table table2;
*/

--ChangeSet nvoxland:3
select (*) from table3;
--rollback empty
               """.trim()

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithMultiLineRollback).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 3

        changeLog.getChangeSets().get(0).getAuthor() == "eK"
        changeLog.getChangeSets().get(0).getId() == "12345"
        changeLog.getChangeSets().get(0).getRollback().getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(0).getRollback().getChanges().get(0)).getSql().replace("\r\n", "\n") == "delete from table1;\ndrop table table1;"

        changeLog.getChangeSets().get(1).getAuthor() == "eK"
        changeLog.getChangeSets().get(1).getId() == "12346"
        changeLog.getChangeSets().get(1).getRollback().getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(1).getRollback().getChanges().get(0)).getSql() == "delete from table2; drop table table2;"

        changeLog.getChangeSets().get(2).getAuthor() == "nvoxland"
        changeLog.getChangeSets().get(2).getId() == "3"
        changeLog.getChangeSets().get(2).getRollback().getChanges().size() == 1
        assert changeLog.getChangeSets().get(2).getRollback().getChanges().get(0) instanceof EmptyChange
    }

    @Unroll
    def parse_MultiLineRollbackEndingOnCodeLine() throws Exception {
        when:
        String changeLogWithMultiLineRollback = """                
--liquibase formatted sql

--changeset eK:12345 (stripComments:false splitStatements:false endDelimiter:X runOnChange:true runAlways:true context:y dbms:mysql runInTransaction:false failOnError:false)
create table table1 (
    id int primary key
);

/* liquibase rollback
 delete from table1;
 drop table table1; */
               """.trim()

        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithMultiLineRollback).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        changeLog.getChangeSets().size() == 1
        changeLog.getChangeSets().get(0).getAuthor() == "eK"
        changeLog.getChangeSets().get(0).getId() == "12345"
        changeLog.getChangeSets().get(0).getRollback().getChanges().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(0).getRollback().getChanges().get(0)).getSql() == "delete from table1; drop table table1;"
    }

    def parse_propertyWithContext() throws Exception {
        given: "a changelog with property and context"
        String changeLogWithGlobalContext =
                "-- liquibase formatted sql \n\n" +
                        "-- property name:DEFAULT_VALUE value:0 context:some.context.value \n" +
                        "-- changeset droy:12345 \n" +
                        "create table test (id int default \${DEFAULT_VALUE}); \n"

        ChangeLogParameters changeLogParameters = new ChangeLogParameters();
        changeLogParameters.setContexts(new Contexts("some.context.value"))

        when: "change log is parsed"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithGlobalContext).parse("asdf.sql", changeLogParameters, new JUnitResourceAccessor())

        then: "change log parameters are created"
        changeLog.getChangeLogParameters().hasValue("DEFAULT_VALUE", changeLog) == true
        changeLog.getChangeLogParameters().getValue("DEFAULT_VALUE", changeLog) == "0"
    }

    def parse_multiplePropertyWithContext() throws Exception {
        given: "a changelog with property and context"
        String changeLogWithGlobalContext =
            "-- liquibase formatted sql \n\n" +
            "-- property name:DEFAULT_VALUE value:0 context:some.context.value \n" +
            "-- property name:DEFAULT_VALUE value:1 context:\"!some.context.value AND !some.other.context.value\" \n" +
            "-- changeset droy:12345 \n" +
            "create table test (id int default \${DEFAULT_VALUE}); \n"

        ChangeLogParameters changeLogParameters = new ChangeLogParameters();
        changeLogParameters.setContexts(new Contexts("another.context.value"))

        when: "change log is parsed"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithGlobalContext).parse("asdf.sql", changeLogParameters, new JUnitResourceAccessor())

        then: "change log parameters are created"
        changeLog.getChangeLogParameters().hasValue("DEFAULT_VALUE", changeLog) == true
        changeLog.getChangeLogParameters().getValue("DEFAULT_VALUE", changeLog) == "1"
    }

    def parse_propertyWithLabels() throws Exception {
        given: "a changelog with property and labels"
        String changeLogWithGlobalContext =
                "-- liquibase formatted sql \n\n" +
                        "-- property name:DEFAULT_VALUE value:0 labels:\"some.label.value, some.other.label.value\" \n" +
                        "-- changeset droy:12345 \n" +
                        "create table test (id int default \${DEFAULT_VALUE}); \n";

        ChangeLogParameters changeLogParameters = new ChangeLogParameters();
        changeLogParameters.setLabels(new LabelExpression("some.label.value"));

        when: "change log is parsed"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithGlobalContext).parse("asdf.sql", changeLogParameters, new JUnitResourceAccessor())

        then: "change log parameters are created"
        changeLog.getChangeLogParameters().hasValue("DEFAULT_VALUE", changeLog) == true
        changeLog.getChangeLogParameters().getValue("DEFAULT_VALUE", changeLog) == "0"
    }

    def parse_multiplePropertyWithleLabels() throws Exception {
        given: "a changelog with property and labels"
        String changeLogWithGlobalContext =
            "-- liquibase formatted sql \n\n" +
            "-- property name:DEFAULT_VALUE value:0 labels:\"some.label.value, some.other.label.value\" \n" +
            "-- property name:DEFAULT_VALUE value:1 labels:another.label.value \n" +
            "-- changeset droy:12345 \n" +
            "create table test (id int default \${DEFAULT_VALUE}); \n";

        ChangeLogParameters changeLogParameters = new ChangeLogParameters();
        changeLogParameters.setLabels(new LabelExpression("another.label.value"));

        when: "change log is parsed"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithGlobalContext).parse("asdf.sql", changeLogParameters, new JUnitResourceAccessor())

        then: "change log parameters are created"
        changeLog.getChangeLogParameters().hasValue("DEFAULT_VALUE", changeLog) == true
        changeLog.getChangeLogParameters().getValue("DEFAULT_VALUE", changeLog) == "1"
    }

    def parse_multiplePropertyWithContextAndLabels() throws Exception {
        given: "a changelog with property, context and labels"
        String changeLogWithGlobalContext =
            "-- liquibase formatted sql \n\n" +
            "-- property name:DEFAULT_VALUE value:0 context:some.context.value labels:some.label.value \n" +
            "-- property name:DEFAULT_VALUE value:1 context:\"!some.context.value\" labels:\"some.other.label.value\" \n" +
            "-- changeset droy:12345 \n" +
            "create table test (id int default \${DEFAULT_VALUE}); \n"

        ChangeLogParameters changeLogParameters = new ChangeLogParameters();
        changeLogParameters.setContexts(new Contexts("another.context.value"))
        changeLogParameters.setLabels(new LabelExpression("some.other.label.value"));

        when: "change log is parsed"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithGlobalContext).parse("asdf.sql", changeLogParameters, new JUnitResourceAccessor())

        then: "change log parameters are created"
        changeLog.getChangeLogParameters().hasValue("DEFAULT_VALUE", changeLog) == true
        changeLog.getChangeLogParameters().getValue("DEFAULT_VALUE", changeLog) == "1"
    }

    def parse_propertyWithDbms() throws Exception {
        given: "a changelog with property and dbms"
        String changeLogWithDbms =
                "-- liquibase formatted sql \n\n" +
                        "-- property name:DEFAULT_VALUE value:0 dbms:oracle,mssql \n" +
                        "-- changeset droy:12345 \n" +
                        "create table test (id int default \${DEFAULT_VALUE}); \n"

        ChangeLogParameters changeLogParameters = new ChangeLogParameters();
        changeLogParameters.setDatabase("mssql");

        when: "change log is parsed"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithDbms).parse("asdf.sql", changeLogParameters, new JUnitResourceAccessor())

        then: "change log parameters are created"
        changeLog.getChangeLogParameters().hasValue("DEFAULT_VALUE", changeLog) == true
        changeLog.getChangeLogParameters().getValue("DEFAULT_VALUE", changeLog) == "0"
    }

    def parseTableExists() throws Exception {
        expect:
        ChangeLogParameters params = new ChangeLogParameters()
        params.set("tablename", "table4")
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(VALID_CHANGELOG_TABLE_EXISTS_CASE).parse("asdf.sql", params, new JUnitResourceAccessor())
        changeLog.getLogicalFilePath() == "asdf.sql"
        changeLog.getChangeSets().size() == 3
        changeLog.getChangeSets().get(2).getPreconditions().nestedPreconditions.size() == 1
        changeLog.getChangeSets().get(2).getPreconditions().nestedPreconditions.name[0] == "tableExists"
        changeLog.getChangeSets().get(2).getPreconditions().nestedPreconditions.get(0).getSerializableFieldValue("tableName") == "table1"
        changeLog.getChangeSets().get(2).getPreconditions().nestedPreconditions.get(0).getSerializableFieldValue("schemaName") == "12345"
    }

    def "parse error empty tableExists precondition when missing table name parameter"() throws Exception {
        given:
        ChangeLogParameters params = new ChangeLogParameters()
        params.set("tablename", "table4")

        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(INVALID_CHANGELOG_TABLE_EXISTS_MISSING_TABLE_NAME).parse("asdf.sql", params, new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Precondition table exists failed because of missing required table name parameter.")
    }

    def "parse error empty viewExists precondition when missing view name parameter"() throws Exception {
        given:
        ChangeLogParameters params = new ChangeLogParameters()
        params.set("tablename", "table4")

        when:
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(INVALID_CHANGELOG_VIEW_EXISTS_MISSING_VIEW_NAME).parse("asdf.sql", params, new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Precondition view exists failed because of missing required view name parameter.")
    }

    def "parse error empty sqlCheck precondition when missing expectedResult parameter"() throws Exception {
        given:
        ChangeLogParameters params = new ChangeLogParameters()
        params.set("tablename", "table4")

        when:
        final String invalid_sql_check_precondition = "--liquibase formatted sql\n" +
                "--changeset test1:test1\n" +
                "--precondition-sql-check\n" +
                "create table pctest2 (id number);"
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(invalid_sql_check_precondition).parse("asdf.sql", params, new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Precondition sql check failed because of missing required expectedResult and sql parameters.")
    }

    def "parse rollbackSqlFile throws exception when no license"() {
        when:
        String changeLogWithRollbackSqlFile = """--liquibase formatted sql

--rollbackSqlFile rollback.sql

--changeset test:1
create table test_table (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithRollbackSqlFile).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using 'rollbackSqlFile in Formatted SQL changelog' requires a valid Liquibase license key")
        e.getMessage().contains("https://liquibase.com/trial")
    }

    def "parse tagDatabase throws exception when no license"() {
        when:
        String changeLogWithTagDatabase = """--liquibase formatted sql

--tagDatabase: v1.0

--changeset test:1
create table test_table (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithTagDatabase).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using 'tagDatabase in Formatted SQL changelog' requires a valid Liquibase license key")
        e.getMessage().contains("https://liquibase.com/trial")
    }

    def "parse include throws exception when no license"() {
        when:
        String changeLogWithInclude = """--liquibase formatted sql

--include file:another-changelog.sql

--changeset test:1
create table test_table (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithInclude).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using 'include in Formatted SQL changelog' requires a valid Liquibase license key")
        e.getMessage().contains("https://liquibase.com/trial")
    }

    def "parse includeAll throws exception when no license"() {
        when:
        String changeLogWithIncludeAll = """--liquibase formatted sql

--includeAll path/to/changelogs/

--changeset test:1
create table test_table (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithIncludeAll).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using 'includeAll in Formatted SQL changelog' requires a valid Liquibase license key")
        e.getMessage().contains("https://liquibase.com/trial")
    }


    @Unroll
    def "parse Pro commands with case insensitive matching: #command"() {
        when:
        String changeLogWithCaseVariation = """--liquibase formatted sql

${command}

--changeset test:1
create table test_table (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithCaseVariation).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using '${expectedCommand} in Formatted SQL changelog' requires a valid Liquibase license key")

        where:
        command                              | expectedCommand
        "--ROLLBACKSQLFILE rollback.sql"     | "rollbackSqlFile"
        "--RollbackSqlFile rollback.sql"     | "rollbackSqlFile"
        "--TAGDATABASE: v1.0"                | "tagDatabase"
        "--TagDatabase: v1.0"                | "tagDatabase"
        "--INCLUDE file:another.sql"         | "include"
        "--Include file:another.sql"         | "include"
        "--INCLUDEALL path/to/files/"        | "includeAll"
        "--IncludeAll path/to/files/"        | "includeAll"
    }

    @Unroll
    def "parse Pro commands with whitespace variations: #command"() {
        when:
        String changeLogWithWhitespace = """--liquibase formatted sql

${command}

--changeset test:1
create table test_table (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithWhitespace).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using '${expectedCommand} in Formatted SQL changelog' requires a valid Liquibase license key")

        where:
        command                                  | expectedCommand
        "   --rollbackSqlFile rollback.sql"      | "rollbackSqlFile"
        "--  rollbackSqlFile   rollback.sql"     | "rollbackSqlFile"
        "  --tagDatabase:  v1.0"                 | "tagDatabase"
        "--  tagDatabase:   v1.0  "              | "tagDatabase"
        "   --include    file:another.sql"       | "include"
        "--   include  file:another.sql  "       | "include"
        "  --includeAll   path/to/files/"        | "includeAll"
        "--  includeAll  path/to/files/  "       | "includeAll"
    }

    def "parse ignores Pro patterns in regular comments"() {
        when:
        String changeLogWithComments = """--liquibase formatted sql

--changeset test:1
create table test_table (id int);
-- This is a comment about rollbackSqlFile functionality
-- Another comment mentioning tagDatabase feature
-- Comment about include and includeAll commands
select * from test_table;
"""
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithComments).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        noExceptionThrown()
        changeLog.getChangeSets().size() == 1
        ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getSql().contains("select * from test_table")
    }

    def "parse handles Pro patterns in SQL content"() {
        when:
        String changeLogWithProPatternsInSQL = """--liquibase formatted sql

--changeset test:1
create table test_table (id int);
insert into test_table values (1, 'rollbackSqlFile');
insert into test_table values (2, 'tagDatabase: v1.0');
insert into test_table values (3, 'include file:test.sql');
insert into test_table values (4, 'includeAll path/test/');
"""
        DatabaseChangeLog changeLog = new MockFormattedSqlChangeLogParser(changeLogWithProPatternsInSQL).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        noExceptionThrown()
        changeLog.getChangeSets().size() == 1
        String sql = ((RawSQLChange) changeLog.getChangeSets().get(0).getChanges().get(0)).getSql()
        sql.contains("insert into test_table values (1, 'rollbackSqlFile')")
        sql.contains("insert into test_table values (2, 'tagDatabase: v1.0')")
        sql.contains("insert into test_table values (3, 'include file:test.sql')")
        sql.contains("insert into test_table values (4, 'includeAll path/test/')")
    }

    def "parse mixed valid and invalid Pro commands throws exception on first invalid"() {
        when:
        String changeLogWithMixedCommands = """--liquibase formatted sql

--rollbackSqlFile rollback.sql

--changeset test:1
create table test_table1 (id int);
--rollback drop table test_table1;

--changeset test:2
create table test_table2 (id int);

--changeset test:3
create table test_table3 (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithMixedCommands).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using 'rollbackSqlFile in Formatted SQL changelog' requires a valid Liquibase license key")
    }

    def "parse changelog with multiple Pro command violations shows first violation"() {
        when:
        String changeLogWithMultipleViolations = """--liquibase formatted sql

--rollbackSqlFile rollback1.sql
--tagDatabase: v1.0
--include file:another.sql
--includeAll path/to/files/

--changeset test:1
create table test_table1 (id int);
"""
        // Force Community mode by ensuring no license
        GroovySpy(LicenseServiceUtils, global: true)
        LicenseServiceUtils.isProLicenseValid() >> false
        
        new MockFormattedSqlChangeLogParser(changeLogWithMultipleViolations).parse("asdf.sql", new ChangeLogParameters(), new JUnitResourceAccessor())

        then:
        def e = thrown(ChangeLogParseException)
        e.getMessage().contains("Error parsing command line: Using 'rollbackSqlFile in Formatted SQL changelog' requires a valid Liquibase license key")
    }

    @LiquibaseService(skip = true)
    private static class MockFormattedSqlChangeLogParser extends FormattedSqlChangeLogParser {
        private String changeLog

        public MockFormattedSqlChangeLogParser(String changeLog) {
            this.changeLog = changeLog
        }

        @Override
        protected InputStream openChangeLogFile(String physicalChangeLogLocation, ResourceAccessor resourceAccessor) throws IOException {
            return new ByteArrayInputStream(changeLog.getBytes())
        }
    }
}
