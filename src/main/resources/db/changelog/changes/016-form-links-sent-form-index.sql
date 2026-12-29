--liquibase formatted sql

--changeset forms:016-form-links-sent-form-index
-- Resending a form looks up and revokes links by sent form.
CREATE INDEX IF NOT EXISTS ix_form_links_sent_form ON form_links (sent_form_id, created_at);
--rollback DROP INDEX IF EXISTS ix_form_links_sent_form;
