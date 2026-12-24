-- Database: postgresql
-- Change Parameter: columns=[column:[
--     name="id"
--     type="int"
-- ], ]
-- Change Parameter: tableName=person
INSERT INTO person (id) OVERRIDING SYSTEM VALUE VALUES (NULL);
