--liquibase formatted sql

--changeset workspace-design:015-workspaces-public-id
-- workspaces.workspace_id held the 6-char public code, while every other table's workspace_id is the UUID FK to
-- workspaces.id. Renaming the code to public_id makes workspace_id mean the UUID everywhere. The REST API keeps
-- exposing the code as "workspaceId", so clients are unaffected.
-- RENAME is metadata-only (no table rewrite), but code built before this changeset reads workspace_id and fails
-- ddl-auto=validate, so ship it together with the matching code and do not keep old instances serving alongside.
--preconditions onFail:MARK_RAN
--precondition-sql-check expectedResult:1 SELECT count(*) FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'workspaces' AND column_name = 'workspace_id'
ALTER TABLE workspaces RENAME COLUMN workspace_id TO public_id;
ALTER TABLE workspaces RENAME CONSTRAINT ux_workspaces_workspace_id TO ux_workspaces_public_id;
--rollback ALTER TABLE workspaces RENAME CONSTRAINT ux_workspaces_public_id TO ux_workspaces_workspace_id;
--rollback ALTER TABLE workspaces RENAME COLUMN public_id TO workspace_id;
