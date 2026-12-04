--liquibase formatted sql

--changeset forms:016-saved-components-global
ALTER TABLE saved_components ADD COLUMN IF NOT EXISTS is_global BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE saved_components ALTER COLUMN workspace_id DROP NOT NULL;
ALTER TABLE saved_components ADD CONSTRAINT ck_saved_components_scope
    CHECK ((is_global AND workspace_id IS NULL) OR (NOT is_global AND workspace_id IS NOT NULL));
CREATE UNIQUE INDEX IF NOT EXISTS ux_saved_components_global_name ON saved_components (upper(name)) WHERE is_global;
--rollback DROP INDEX IF EXISTS ux_saved_components_global_name;
--rollback DELETE FROM saved_components WHERE is_global;
--rollback ALTER TABLE saved_components DROP CONSTRAINT IF EXISTS ck_saved_components_scope;
--rollback ALTER TABLE saved_components ALTER COLUMN workspace_id SET NOT NULL;
--rollback ALTER TABLE saved_components DROP COLUMN IF EXISTS is_global;

--changeset forms:017-saved-components-global-seed runOnChange:true
-- Global components, exactly as in docs/commonComponent.json. runOnChange: editing this changeset re-runs it,
-- so the rows are upserted and any global component no longer listed here is removed.
INSERT INTO saved_components (id, workspace_id, is_global, name, content, fields, created_by, created_at) VALUES
    ('6f1c2a10-0001-4c6e-9a51-000000000001', NULL, TRUE, 'Form title banner',
     '{"blocks":[{"tag":"h1","style":{"textAlign":"center"},"children":[{"text":"Form Title","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"32px"}}]},{"tag":"p","style":{"textAlign":"center"},"children":[{"text":"Add a short description or instructions for whoever fills in this form.","style":{"color":"#6B7C87","fontSize":"14px"}}]},{"tag":"hr","className":"divider","style":{"borderTop":"3px solid #2B6F8C"}}]}'::jsonb,
     '[]'::jsonb,
     NULL, now()),
    ('6f1c2a10-0002-4c6e-9a51-000000000002', NULL, TRUE, 'Section heading',
     '{"blocks":[{"tag":"h2","style":{"backgroundColor":"#E8F2F6","border":"1px solid #C9DFE8","padding":"4px 8px"},"children":[{"text":"Section title","style":{"fontWeight":700,"color":"#14323F","fontSize":"18px"}}]},{"tag":"p","children":[{"text":"Add a short instruction for this section here.","style":{"color":"#6B7C87","fontSize":"13px","fontStyle":"italic"}}]}]}'::jsonb,
     '[]'::jsonb,
     NULL, now()),
    ('6f1c2a10-0003-4c6e-9a51-000000000003', NULL, TRUE, 'Contact information',
     '{"blocks":[{"tag":"h3","style":{"border":"1px solid #C9DFE8","backgroundColor":"#E8F2F6","padding":"4px 8px"},"children":[{"text":"Contact information","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"18px"}}]},{"tag":"p","style":{"display":"flex","flexWrap":"wrap","alignItems":"center","justifyContent":"space-between","gap":"4px 8px"},"children":[{"field":"firstName","style":{"width":"48%"}},{"field":"lastName","style":{"width":"48%"}}]},{"tag":"p","style":{"display":"flex","flexWrap":"wrap","alignItems":"center","justifyContent":"space-between","gap":"4px 8px"},"children":[{"field":"email","style":{"width":"48%"}},{"field":"phone","style":{"width":"48%"}}]},{"tag":"p","children":[{"field":"company","style":{"width":"100%"}}]},{"tag":"p","children":[{"field":"address","style":{"width":"100%"}}]}]}'::jsonb,
     '[{"id":"fld-firstName","name":"firstName","label":"First name","type":"Input","required":true,"config":{"format":"Plain","maxLength":50},"children":[]},{"id":"fld-lastName","name":"lastName","label":"Last name","type":"Input","required":true,"config":{"format":"Plain","maxLength":50},"children":[]},{"id":"fld-email","name":"email","label":"Email","type":"Input","required":true,"config":{"format":"Plain","maxLength":100},"children":[]},{"id":"fld-phone","name":"phone","label":"Phone","type":"Input","required":false,"config":{"format":"Plain","maxLength":20},"children":[]},{"id":"fld-company","name":"company","label":"Company or organization","type":"Input","required":false,"config":{"format":"Plain","maxLength":100},"children":[]},{"id":"fld-address","name":"address","label":"Address","type":"Input","required":false,"config":{"format":"TextArea","maxLength":300},"children":[]}]'::jsonb,
     NULL, now()),
    ('6f1c2a10-0004-4c6e-9a51-000000000004', NULL, TRUE, 'Checklist table',
     '{"blocks":[{"tag":"h3","style":{"border":"1px solid #C9DFE8","backgroundColor":"#E8F2F6","padding":"4px 8px"},"children":[{"text":"Checklist","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"18px"}}]},{"tag":"p","children":[{"text":"Tick every item that applies and add the date and any notes.","style":{"color":"#6B7C87","fontSize":"13px"}}]},{"tag":"p","children":[{"field":"checklist","style":{"width":"100%"}}]},{"tag":"p","children":[{"field":"comments","style":{"width":"100%"}}]}]}'::jsonb,
     '[{"id":"fld-checklist","name":"checklist","label":"","type":"Table","required":false,"config":{"columns":[{"id":"col-done","label":"Done","type":"Checkbox"},{"id":"col-date","label":"Date","type":"Date"},{"id":"col-notes","label":"Notes","type":"Text"}],"rowLabels":["Item 1","Item 2","Item 3","Item 4","Item 5"],"allowAddRows":true},"children":[]},{"id":"fld-comments","name":"comments","label":"Additional comments","type":"Input","required":false,"config":{"format":"TextArea","maxLength":500},"children":[]}]'::jsonb,
     NULL, now()),
    ('6f1c2a10-0005-4c6e-9a51-000000000005', NULL, TRUE, 'Consent and signature',
     '{"blocks":[{"tag":"h3","style":{"border":"1px solid #C9DFE8","backgroundColor":"#E8F2F6","padding":"4px 8px"},"children":[{"text":"Consent","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"18px"}}]},{"tag":"blockquote","children":[{"text":"I confirm that the information provided is accurate and I agree to the terms of this form and to the use of my details for the purpose it was collected.","style":{"fontSize":"13px","color":"#33434d"}}]},{"tag":"p","children":[{"field":"agree"}]},{"tag":"p","children":[{"field":"signature","style":{"width":"100%"}}]},{"tag":"p","children":[{"field":"signedOn","style":{"width":"48%"}}]}]}'::jsonb,
     '[{"id":"fld-agree","name":"agree","label":"I have read and agree to the above.","type":"Checkbox","required":true,"config":{},"children":[]},{"id":"fld-signature","name":"signature","label":"Signature","type":"Signature","required":true,"config":{},"children":[]},{"id":"fld-signedOn","name":"signedOn","label":"Date","type":"Date","required":true,"config":{},"children":[]}]'::jsonb,
     NULL, now())
ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, content = EXCLUDED.content, fields = EXCLUDED.fields;
DELETE FROM saved_components WHERE is_global AND id NOT IN ('6f1c2a10-0001-4c6e-9a51-000000000001', '6f1c2a10-0002-4c6e-9a51-000000000002', '6f1c2a10-0003-4c6e-9a51-000000000003', '6f1c2a10-0004-4c6e-9a51-000000000004', '6f1c2a10-0005-4c6e-9a51-000000000005');
--rollback DELETE FROM saved_components WHERE id IN ('6f1c2a10-0001-4c6e-9a51-000000000001', '6f1c2a10-0002-4c6e-9a51-000000000002', '6f1c2a10-0003-4c6e-9a51-000000000003', '6f1c2a10-0004-4c6e-9a51-000000000004', '6f1c2a10-0005-4c6e-9a51-000000000005');
