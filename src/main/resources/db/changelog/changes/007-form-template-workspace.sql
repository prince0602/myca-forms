--liquibase formatted sql

--changeset forms:012-form-templates-workspace
-- Release 1 of workspace-scoping templates. The column is nullable so existing (demo) templates survive; they are
-- assigned to a workspace by a manual UPDATE after this deploy, and a later changeset sets NOT NULL once no row is
-- left unassigned. Current code does not map the column (ddl-auto=validate ignores extra columns), so this is inert.
-- A nullable column without a default is a metadata-only change in PostgreSQL (no table rewrite).
ALTER TABLE form_templates
    ADD COLUMN IF NOT EXISTS workspace_id UUID;
ALTER TABLE form_templates
    ADD CONSTRAINT fk_form_templates_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces (id);
-- Workspace-scoped list (newest first) and active-name uniqueness check. The global ix_form_templates_status_name
-- is still used by the current code and is dropped in the release that switches queries to these.
CREATE INDEX IF NOT EXISTS ix_form_templates_workspace_updated ON form_templates (workspace_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS ix_form_templates_workspace_status_name ON form_templates (workspace_id, status, upper(name));
--rollback DROP INDEX IF EXISTS ix_form_templates_workspace_status_name;
--rollback DROP INDEX IF EXISTS ix_form_templates_workspace_updated;
--rollback ALTER TABLE form_templates DROP CONSTRAINT IF EXISTS fk_form_templates_workspace;
--rollback ALTER TABLE form_templates DROP COLUMN IF EXISTS workspace_id;

--changeset forms:013-saved-components-workspace
-- Same as forms:012 for saved components: nullable now, backfilled manually, NOT NULL in a later release.
ALTER TABLE saved_components
    ADD COLUMN IF NOT EXISTS workspace_id UUID;
ALTER TABLE saved_components
    ADD CONSTRAINT fk_saved_components_workspace FOREIGN KEY (workspace_id) REFERENCES workspaces (id);
-- Workspace-scoped list ordered by name, and case-insensitive name lookup within a workspace.
CREATE INDEX IF NOT EXISTS ix_saved_components_workspace_name ON saved_components (workspace_id, upper(name));
--rollback DROP INDEX IF EXISTS ix_saved_components_workspace_name;
--rollback ALTER TABLE saved_components DROP CONSTRAINT IF EXISTS fk_saved_components_workspace;
--rollback ALTER TABLE saved_components DROP COLUMN IF EXISTS workspace_id;
