# AGENTS.md

This file provides guidance to AI coding agents when working with code in this repository.

## Build & test

Java 17, Maven (use the wrapper `./mvnw`). Default branch is `main`.

```bash
./mvnw -B clean install -DskipTests                       # build everything
./mvnw -B -P skip-integration-tests clean test package    # what CI runs for unit tests
./mvnw -pl liquibase-standard test                         # one module
./mvnw -pl liquibase-standard test -Dtest=SomeTest         # one test class (JUnit or Spock)
./mvnw -pl liquibase-standard test -Dtest='SomeSpec#feature name'   # single Spock feature
```

- New tests should be written in **Spock** (Groovy, `src/test/groovy`); older JUnit tests live in `src/test/java` and are migrated opportunistically.
- Surefire is configured with `failIfNoTests=true`, so `-Dtest=...` against a module that has no match fails — `-pl` the right module, or pass both `-Dsurefire.failIfNoTests=false` and `-Dsurefire.failIfNoSpecifiedTests=false`.
- `./mvnw -B clean verify` also runs the integration tests, but by default only against h2, hsqldb and sqlite. CI runs one job per database, passing the test system, license acceptance and a test filter as `-D` options (see `.github/workflows/ci-test.yml`).

### Integration tests / test systems
Database-backed tests use `TestSystemFactory` (module `liquibase-extension-testing`), e.g. `getTestSystem("mysql")`. Systems are configured in `liquibase-extension-testing/src/main/resources/liquibase.sdk.yaml` and usually start via Docker/Testcontainers. By default only in-memory DBs (h2, hsqldb, sqlite) run; tests for other platforms are auto-ignored. To enable more, create the git-ignored `liquibase.sdk.local.yml` next to it and set `liquibase.sdk.testSystem.test` (e.g. `mysql,h2,mssql`, optionally with version/profile like `h2?version=2.0.206` or `mssql:case-sensitive`). Some containers, such as `mssql`, only start if their license is accepted: add the system to `liquibase.sdk.testSystem.acceptLicenses`, but only if the user accepts that license. Adding a new DB means a `DatabaseTestSystem` subclass overriding `createContainerWrapper()` plus a testcontainers dependency in `liquibase-extension-testing/pom.xml`.

## Architecture

Multi-module Maven build (root `pom.xml`). Note the non-obvious split:

- **`liquibase-standard`** — where almost all the real source lives (`src/main/java/liquibase/...`). Despite its name, `liquibase-core` is **not** where the core code is.
- **`liquibase-core`** — thin packaging module that depends on `liquibase-standard` + `liquibase-cli` (+ opencsv, picocli, jaxb) to produce the published `liquibase-core` jar; has no `src/main`.
- **`liquibase-cli`** — picocli-based command line front end.
- `liquibase-maven-plugin`, `liquibase-snowflake` (Snowflake extension), `liquibase-dist` (distribution/packaging), `liquibase-extension-testing` (test-system framework + `liquibase sdk` commands), `liquibase-integration-tests`.

### Core design in `liquibase-standard`
Everything is extension-point driven through service discovery (`META-INF/services/*`, e.g. `liquibase.change.Change`, `liquibase.database.Database`, `liquibase.sqlgenerator.SqlGenerator`, `liquibase.snapshot.SnapshotGenerator`, `liquibase.parser.ChangeLogParser`, `liquibase.diff.*`). Adding a new implementation generally requires registering it in the matching services file. Exception: in `liquibase-standard`, the build generates the services files for `liquibase.command.CommandStep` and the other types listed under `serviceloader-maven-plugin` in its `pom.xml`, so don't register those by hand there. Other modules, such as `liquibase-extension-testing`, still need to register them.

- **`Scope`** (`liquibase.Scope`) — thread-local, hierarchical context object carrying configuration, logging, resource accessor, UI, singletons. Work is run via `Scope.child(...)`; most "global" state is looked up from the current scope, not statics.
- **Plugins** (`liquibase.plugin`) — factories pick the implementation with the highest `getPriority()` that supports the input. Many extend `AbstractPluginFactory` (e.g. `ChangeFactory`); some, such as `DatabaseFactory` and `SqlGeneratorFactory`, are standalone but also use `getPriority()`.
- **Change pipeline** — a changelog is parsed (`parser`: XML/YAML/JSON/SQL/formatted SQL) into `DatabaseChangeLog` → `ChangeSet` → `Change` objects (`liquibase.change`). Each `Change` produces `SqlStatement`s (`liquibase.statement`), which `SqlGenerator`s (`liquibase.sqlgenerator`) convert to database-specific SQL, executed through an `Executor` against a `Database` (`liquibase.database.core.*` per vendor). Changeset history lives in DATABASECHANGELOG via `ChangeLogHistoryService`; locking via `LockService`.
- **Commands** (`liquibase.command`) — commands (`update`, `rollback`, `diff`, …) are composed of pipelined `CommandStep`s (`liquibase.command.core.*CommandStep`) with typed `CommandArgumentDefinition`s (new commands should implement `CommandStep`; `LiquibaseCommand` is deprecated); the CLI, Maven plugin, and `Liquibase` facade class all invoke the same command framework.
- **Snapshot/diff** — `snapshot` + `structure` model database objects; `diff` compares snapshots and generates changelogs via `ChangeGenerator`s.
- **Configuration** (`liquibase.configuration`) — `ConfigurationDefinition`s resolved through ordered `ConfigurationValueProvider`s (CLI args, env vars, properties files, system properties).

When adding vendor-specific behavior, expect to touch several layers (Database class, SqlGenerator, SnapshotGenerator, DataType, and often the services files).
