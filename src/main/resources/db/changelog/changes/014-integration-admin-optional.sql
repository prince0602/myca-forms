--liquibase formatted sql

--changeset integrations:002-admin-name-phone-optional
-- Only the admin email stays required on the activation form; name and phone are optional contact details.
ALTER TABLE integration_connections ALTER COLUMN admin_name DROP NOT NULL;
ALTER TABLE integration_connections ALTER COLUMN admin_phone DROP NOT NULL;
--rollback UPDATE integration_connections SET admin_name = '' WHERE admin_name IS NULL;
--rollback UPDATE integration_connections SET admin_phone = '' WHERE admin_phone IS NULL;
--rollback ALTER TABLE integration_connections ALTER COLUMN admin_name SET NOT NULL;
--rollback ALTER TABLE integration_connections ALTER COLUMN admin_phone SET NOT NULL;
