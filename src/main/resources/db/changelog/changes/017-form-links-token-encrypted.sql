--liquibase formatted sql

--changeset forms:017-form-links-token-encrypted
-- Lets the sent-forms API return the link again. Existing links only have a hash, so they stay NULL.
ALTER TABLE form_links ADD COLUMN IF NOT EXISTS token_encrypted VARCHAR(255);
--rollback ALTER TABLE form_links DROP COLUMN IF EXISTS token_encrypted;
