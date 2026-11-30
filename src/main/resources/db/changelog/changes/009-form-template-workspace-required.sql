--liquibase formatted sql

--changeset forms:014-form-templates-workspace-not-null
-- Release 3 of workspace-scoping templates: every template must now belong to a workspace. Rows left NULL by
-- forms:012 must have been assigned by the manual UPDATE; if any remain, the deploy stops here instead of failing
-- halfway. Fix: UPDATE form_templates SET workspace_id = (SELECT id FROM workspaces WHERE public_id = '<code>')
-- WHERE workspace_id IS NULL; then restart.
--preconditions onFail:HALT onFailMessage:form_templates has rows without workspace_id; assign them to a workspace (see changeset comment), then restart
--precondition-sql-check expectedResult:0 SELECT count(*) FROM form_templates WHERE workspace_id IS NULL
ALTER TABLE form_templates ALTER COLUMN workspace_id SET NOT NULL;
-- Replaced by ix_form_templates_workspace_status_name (forms:012); no query uses the global index any more.
DROP INDEX IF EXISTS ix_form_templates_status_name;
--rollback CREATE INDEX IF NOT EXISTS ix_form_templates_status_name ON form_templates (status, upper(name));
--rollback ALTER TABLE form_templates ALTER COLUMN workspace_id DROP NOT NULL;

--changeset forms:015-saved-components-workspace-not-null
--preconditions onFail:HALT onFailMessage:saved_components has rows without workspace_id; assign them to a workspace, then restart
--precondition-sql-check expectedResult:0 SELECT count(*) FROM saved_components WHERE workspace_id IS NULL
ALTER TABLE saved_components ALTER COLUMN workspace_id SET NOT NULL;
--rollback ALTER TABLE saved_components ALTER COLUMN workspace_id DROP NOT NULL;
