-- Database: postgresql
-- Change Parameter: columns=[column:[
--     name="id"
--     type="int"
-- ], ]
-- Change Parameter: file=com/example/users.csv
-- Change Parameter: tableName=person
INSERT INTO person (username, fullname) OVERRIDING SYSTEM VALUE VALUES ('nvoxland', ' Nathan Voxland');
INSERT INTO person (username, fullname) OVERRIDING SYSTEM VALUE VALUES ('bob', ' Bob Bobson');
