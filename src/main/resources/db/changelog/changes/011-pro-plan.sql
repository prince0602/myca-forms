--liquibase formatted sql

--changeset plans:005-pro-plan
-- Pro plan (PR1): 1,100 forms a month, up to 7 users, integrations. Widens the plan CHECK constraints; existing rows are untouched.
-- Rollback fails while any workspace, payment or plan_limits row still uses PRO; move those off PRO first.
ALTER TABLE workspaces         DROP CONSTRAINT ck_workspaces_plan;
ALTER TABLE workspaces         ADD  CONSTRAINT ck_workspaces_plan         CHECK (plan IN ('FREE', 'PLUS', 'PRO'));
ALTER TABLE plan_limits        DROP CONSTRAINT ck_plan_limits_plan;
ALTER TABLE plan_limits        ADD  CONSTRAINT ck_plan_limits_plan        CHECK (plan IN ('FREE', 'PLUS', 'PRO'));
ALTER TABLE workspace_payments DROP CONSTRAINT ck_workspace_payments_plan;
ALTER TABLE workspace_payments ADD  CONSTRAINT ck_workspace_payments_plan CHECK (plan IN ('FREE', 'PLUS', 'PRO'));
INSERT INTO plan_limits (plan, monthly_limit) VALUES ('PRO', 1100)
ON CONFLICT (plan) DO NOTHING;
--rollback DELETE FROM plan_limits WHERE plan = 'PRO';
--rollback ALTER TABLE workspace_payments DROP CONSTRAINT ck_workspace_payments_plan;
--rollback ALTER TABLE workspace_payments ADD  CONSTRAINT ck_workspace_payments_plan CHECK (plan IN ('FREE', 'PLUS'));
--rollback ALTER TABLE plan_limits DROP CONSTRAINT ck_plan_limits_plan;
--rollback ALTER TABLE plan_limits ADD  CONSTRAINT ck_plan_limits_plan CHECK (plan IN ('FREE', 'PLUS'));
--rollback ALTER TABLE workspaces DROP CONSTRAINT ck_workspaces_plan;
--rollback ALTER TABLE workspaces ADD  CONSTRAINT ck_workspaces_plan CHECK (plan IN ('FREE', 'PLUS'));
