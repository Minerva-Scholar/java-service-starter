CREATE TABLE migrated_item (id INT PRIMARY KEY);
SELECT pg_sleep(4);
INSERT INTO migrated_item (id) VALUES (1);
