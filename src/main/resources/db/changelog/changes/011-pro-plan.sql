--liquibase formatted sql

--changeset plans:005-pro-plan splitStatements:false
--validCheckSum: ANY
DO $$
DECLARE
    t   TEXT;
    con RECORD;
BEGIN
    FOREACH t IN ARRAY ARRAY['workspaces', 'plan_limits', 'workspace_payments'] LOOP
        FOR con IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = ANY (c.conkey)
            WHERE c.conrelid = t::regclass
              AND c.contype = 'c'
              AND a.attname = 'plan'
        LOOP
            EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', t, con.conname);
        END LOOP;
    END LOOP;
END $$;
ALTER TABLE workspaces         ADD CONSTRAINT ck_workspaces_plan         CHECK (plan IN ('FREE', 'PLUS', 'PRO'));
ALTER TABLE plan_limits        ADD CONSTRAINT ck_plan_limits_plan        CHECK (plan IN ('FREE', 'PLUS', 'PRO'));
ALTER TABLE workspace_payments ADD CONSTRAINT ck_workspace_payments_plan CHECK (plan IN ('FREE', 'PLUS', 'PRO'));
INSERT INTO plan_limits (plan, monthly_limit) VALUES ('PRO', 1100)
ON CONFLICT (plan) DO NOTHING;
--rollback DELETE FROM plan_limits WHERE plan = 'PRO';
--rollback ALTER TABLE workspace_payments DROP CONSTRAINT ck_workspace_payments_plan;
--rollback ALTER TABLE workspace_payments ADD  CONSTRAINT ck_workspace_payments_plan CHECK (plan IN ('FREE', 'PLUS'));
--rollback ALTER TABLE plan_limits DROP CONSTRAINT ck_plan_limits_plan;
--rollback ALTER TABLE plan_limits ADD  CONSTRAINT ck_plan_limits_plan CHECK (plan IN ('FREE', 'PLUS'));
--rollback ALTER TABLE workspaces DROP CONSTRAINT ck_workspaces_plan;
--rollback ALTER TABLE workspaces ADD  CONSTRAINT ck_workspaces_plan CHECK (plan IN ('FREE', 'PLUS'));
