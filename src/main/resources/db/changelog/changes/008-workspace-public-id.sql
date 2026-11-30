--liquibase formatted sql

-- History: changeset workspace-design:015-workspaces-public-id renamed the constraint by its expected name
-- (ux_workspaces_workspace_id). It succeeded where the table was created by changeset 001, but failed in prod, where
-- the table predates Liquibase and the unique constraint has a different, generated name. Postgres rolled that
-- failed run back, so 015 is not recorded there. 015 is replaced by 016 below (new id, so databases where 015 already
-- ran keep a valid checksum history; there the precondition finds no workspace_id column and marks 016 as ran).

--changeset workspace-design:016-workspaces-public-id splitStatements:false
-- workspaces.workspace_id held the 6-char public code, while every other table's workspace_id is the UUID FK to
-- workspaces.id. Renaming the code to public_id makes workspace_id mean the UUID everywhere. The REST API keeps
-- exposing the code as "workspaceId", so clients are unaffected.
-- The single-column unique constraint on the column is found in the catalog and renamed whatever it is called; if
-- none exists, only the column is renamed. RENAME is metadata-only (no table rewrite), but older application code
-- reads workspace_id and fails ddl-auto=validate, so ship it with the matching code.
--preconditions onFail:MARK_RAN
--precondition-sql-check expectedResult:1 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'workspaces' AND column_name = 'workspace_id'
ALTER TABLE workspaces RENAME COLUMN workspace_id TO public_id;
DO $$
DECLARE
    existing_name text;
BEGIN
    SELECT con.conname INTO existing_name
      FROM pg_constraint con
      JOIN pg_attribute att ON att.attrelid = con.conrelid AND att.attnum = con.conkey[1]
     WHERE con.conrelid = 'workspaces'::regclass
       AND con.contype = 'u'
       AND cardinality(con.conkey) = 1
       AND att.attname = 'public_id'
     LIMIT 1;
    IF existing_name IS NOT NULL AND existing_name <> 'ux_workspaces_public_id' THEN
        EXECUTE format('ALTER TABLE workspaces RENAME CONSTRAINT %I TO ux_workspaces_public_id', existing_name);
    END IF;
END $$;
--rollback ALTER TABLE workspaces RENAME COLUMN public_id TO workspace_id;
