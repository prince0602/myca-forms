--liquibase formatted sql

--changeset integrations:001-integration-connections
-- One EMR connection per workspace at a time (PR3, PR5). The access token is a permanent secret that reads patient
-- data, so only its AES-GCM ciphertext is stored and it is wiped on disconnect.
CREATE TABLE IF NOT EXISTS integration_connections (
    id                            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id                  UUID         NOT NULL REFERENCES workspaces (id),
    category                      VARCHAR(20)  NOT NULL,
    product                       VARCHAR(30)  NOT NULL,
    status                        VARCHAR(20)  NOT NULL,
    practice_name                 VARCHAR(200) NOT NULL,
    admin_name                    VARCHAR(200) NOT NULL,
    admin_email                   VARCHAR(320) NOT NULL,
    admin_phone                   VARCHAR(25)  NOT NULL,
    login_entry_mode              VARCHAR(20)  NOT NULL,
    emr_instance_domain           VARCHAR(255) NOT NULL,
    user_not_used_confirmed       BOOLEAN      NOT NULL,
    contract_allows_integrations  BOOLEAN      NOT NULL,
    baa_version                   VARCHAR(20)  NOT NULL,
    pro_plan_agreed               BOOLEAN      NOT NULL,
    submitted_by                  UUID         NOT NULL REFERENCES users (id),
    submitted_at                  TIMESTAMPTZ  NOT NULL,
    submitted_ip                  VARCHAR(45),
    submitted_user_agent          VARCHAR(512),
    access_token_encrypted        TEXT,
    login_entered_at              TIMESTAMPTZ,
    connected_at                  TIMESTAMPTZ,
    needs_attention               BOOLEAN      NOT NULL DEFAULT false,
    last_checked_at               TIMESTAMPTZ,
    disconnected_by               UUID         REFERENCES users (id),
    disconnected_at               TIMESTAMPTZ,
    created_at                    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at                    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                       BIGINT,
    CONSTRAINT ck_integration_connections_category CHECK (category IN ('EMR')),
    CONSTRAINT ck_integration_connections_product  CHECK (product IN ('ECLINICALWORKS', 'ATHENAHEALTH', 'PRACTICE_FUSION', 'MODMED_EMA', 'MODMED_GASTRO')),
    CONSTRAINT ck_integration_connections_status   CHECK (status IN ('SUBMITTED', 'LOGIN_ENTERED', 'ACTIVATED', 'CONNECTED', 'DISCONNECTED')),
    CONSTRAINT ck_integration_connections_mode     CHECK (login_entry_mode IN ('SELF', 'EMAIL_COLLEAGUE'))
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_integration_connections_active
    ON integration_connections (workspace_id) WHERE status <> 'DISCONNECTED';
CREATE INDEX IF NOT EXISTS ix_integration_connections_workspace
    ON integration_connections (workspace_id, created_at DESC);
--rollback DROP TABLE integration_connections;

--changeset integrations:002-recipients-imported
-- EMR patients often have no email, so email becomes optional and imported people are identified by their source
-- link. Imported recipients only show in the main list once a form is sent to them (D8).
-- Rollback fails while any recipient has no email; give those recipients an email or delete them first.
ALTER TABLE recipients
    ALTER COLUMN email DROP NOT NULL,
    ADD COLUMN IF NOT EXISTS origin       VARCHAR(10) NOT NULL DEFAULT 'MANUAL',
    ADD COLUMN IF NOT EXISTS last_sent_at TIMESTAMPTZ,
    ADD CONSTRAINT ck_recipients_origin CHECK (origin IN ('MANUAL', 'IMPORTED'));
CREATE INDEX IF NOT EXISTS ix_recipients_workspace_name
    ON recipients (workspace_id, lower(last_name), lower(first_name));
--rollback DROP INDEX IF EXISTS ix_recipients_workspace_name;
--rollback ALTER TABLE recipients DROP CONSTRAINT ck_recipients_origin, DROP COLUMN last_sent_at, DROP COLUMN origin, ALTER COLUMN email SET NOT NULL;

--changeset integrations:003-recipient-source-links
-- A recipient's record in a connected source (10.6). Links are deactivated on disconnect, never deleted.
-- source_fields holds only the contact fields we keep (RS7); clinical data is dropped before saving.
CREATE TABLE IF NOT EXISTS recipient_source_links (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    recipient_id    UUID         NOT NULL REFERENCES recipients (id),
    connection_id   UUID         NOT NULL REFERENCES integration_connections (id),
    workspace_id    UUID         NOT NULL REFERENCES workspaces (id),
    product         VARCHAR(30)  NOT NULL,
    external_id     VARCHAR(100) NOT NULL,
    source_fields   JSONB,
    active          BOOLEAN      NOT NULL DEFAULT true,
    deactivated_at  TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version         BIGINT,
    CONSTRAINT ux_recipient_source_links_external UNIQUE (connection_id, external_id)
);
CREATE INDEX IF NOT EXISTS ix_recipient_source_links_recipient ON recipient_source_links (recipient_id);
--rollback DROP TABLE recipient_source_links;

--changeset integrations:004-workspace-lookups
-- EMR lookups used this billing cycle, against the 3,000 fair-use cap (PR6). Reset with forms_used.
ALTER TABLE workspaces
    ADD COLUMN IF NOT EXISTS lookups_used INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_workspaces_lookups_used CHECK (lookups_used >= 0);
--rollback ALTER TABLE workspaces DROP CONSTRAINT ck_workspaces_lookups_used, DROP COLUMN lookups_used;
