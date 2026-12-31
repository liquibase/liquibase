# Preserving column types when changing nullability

For SQL Server, MySQL, MariaDB, and Informix, the SQL that changes column
nullability must also specify the column's data type.

`addNotNullConstraint` and `dropNotNullConstraint` can omit `columnDataType`.
Liquibase then reads the existing column type from a database snapshot when
generating the SQL, including type parameters such as length and precision/scale.
Inferred native types do not undergo logical type conversion: for example,
SQL Server `ntext` remains `ntext` rather than becoming `nvarchar(max)`.
SQL Server alias types retain their own schema-qualified names, independently
of the table schema, without repeating their underlying length or precision.
MySQL/MariaDB JDBC display lengths (such as `DATE` length 10) are not rendered
as SQL parameters; valid `VARCHAR` lengths and `DECIMAL` precision/scale remain.
This avoids having to repeat the type in the changelog:

```xml
<addNotNullConstraint tableName="my_table" columnName="no_of_bugs"/>
```

If `no_of_bugs` is a SQL Server `BIGINT`, this generates:

```sql
ALTER TABLE my_table ALTER COLUMN no_of_bugs bigint NOT NULL;
```

The lookup is deferred until SQL generation so columns created or altered by
earlier executed changes can be inspected. Inferred types are not stored in the
change or statement. Automatic rollback uses the same lookup mechanism.

## Compatibility and limitations

- An explicitly supplied `columnDataType` retains its existing behavior. It is
  not checked against the database and can still change the type. Omit it to use
  the current type; use `modifyDataType` for intentional type changes.
- Validation does not query the database to resolve an omitted type. If the
  column or its type cannot be read during SQL generation, generation fails with
  guidance to specify `columnDataType` explicitly rather than guessing a type.
- SQL previews do not execute earlier changes. When generating SQL for a column
  that does not yet exist, or whose type an earlier unexecuted change will alter,
  specify the type that the column will have at that point in the script.
- Offline SQL generation requires an offline snapshot containing the column, or
  an explicit `columnDataType`.
- Native MySQL `BIT`/`TINYINT` types are resolved from
  `INFORMATION_SCHEMA.COLUMNS.COLUMN_TYPE`, since Connector/J can report both
  `BIT(1)` and `TINYINT(1)` as `BIT(1)`. MariaDB `BIT` types use the same query to
  recover widths that are not retained in snapshots, such as `BIT(8)`.
  MySQL/MariaDB spatial types also use this query to retain subtype restrictions
  such as `POINT` when JDBC reports the broader `GEOMETRY` type.
  `TIME` also uses the native definition to preserve fractional precision rather
  than interpreting JDBC display widths as precision.
  These types require a live metadata query;
  for offline generation, specify `columnDataType` explicitly. Native MySQL and
  MariaDB `ENUM`/`SET` definitions are retained without parsing their members.
- This enhancement infers the data type only. It does not introduce preservation
  of other column attributes, such as MySQL/MariaDB defaults, comments, or
  auto-increment settings. Existing database-specific warnings still apply.
- Databases whose nullability syntax does not require the column type do not
  perform this lookup. Existing null-value handling is unchanged.