--liquibase formatted sql

--changeset schema-cleanup:001-drop-hibernate-generated-checks splitStatements:false
DO $$
DECLARE
    con RECORD;
BEGIN
    FOR con IN
        SELECT c.conrelid::regclass AS tbl, c.conname
        FROM pg_constraint c
        WHERE c.contype = 'c'
          AND c.conrelid <> 0
          AND c.connamespace = current_schema()::regnamespace
          AND c.conname NOT LIKE 'ck\_%'
    LOOP
        RAISE NOTICE 'Dropping Hibernate-generated check % on %', con.conname, con.tbl;
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', con.tbl, con.conname);
    END LOOP;
END $$;
--rollback SELECT 1;
