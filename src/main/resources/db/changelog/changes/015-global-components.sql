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

--changeset forms:017-saved-components-global-seed
INSERT INTO saved_components (id, workspace_id, is_global, name, content, fields, created_by, created_at) VALUES (
    '6f1c2a10-0001-4c6e-9a51-000000000001', NULL, TRUE, 'Form title banner',
    '{"blocks":[{"tag":"h1","style":{"textAlign":"center"},"children":[{"text":"Patient Intake Form","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"32px"}}]},{"tag":"p","style":{"textAlign":"center"},"children":[{"text":"Please complete every section before your visit. It takes about 5 minutes.","style":{"color":"#6B7C87","fontSize":"14px"}}]},{"tag":"hr","className":"divider","style":{"borderTop":"3px solid #2B6F8C"}}]}'::jsonb,
    '[]'::jsonb,
    NULL, now())
ON CONFLICT (id) DO NOTHING;
INSERT INTO saved_components (id, workspace_id, is_global, name, content, fields, created_by, created_at) VALUES (
    '6f1c2a10-0002-4c6e-9a51-000000000002', NULL, TRUE, 'Section heading',
    '{"blocks":[{"tag":"h2","style":{"backgroundColor":"#E8F2F6","border":"1px solid #C9DFE8","padding":"4px 8px"},"children":[{"text":"Section title","style":{"fontWeight":700,"color":"#14323F","fontSize":"18px"}}]},{"tag":"p","children":[{"text":"Add a short instruction for this section here.","style":{"color":"#6B7C87","fontSize":"13px","fontStyle":"italic"}}]}]}'::jsonb,
    '[]'::jsonb,
    NULL, now())
ON CONFLICT (id) DO NOTHING;
INSERT INTO saved_components (id, workspace_id, is_global, name, content, fields, created_by, created_at) VALUES (
    '6f1c2a10-0003-4c6e-9a51-000000000003', NULL, TRUE, 'Patient information',
    '{"blocks":[{"tag":"h3","style":{"border":"1px solid #C9DFE8","backgroundColor":"#E8F2F6","padding":"4px 8px"},"children":[{"text":"Patient information","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"18px"}}]},{"tag":"p","style":{"display":"flex","flexWrap":"wrap","alignItems":"center","justifyContent":"space-between","gap":"4px 8px"},"children":[{"text":"First name","style":{"fontWeight":700,"color":"#14323F"}},{"field":"firstName"},{"text":"Last name","style":{"fontWeight":700,"color":"#14323F"}},{"field":"lastName"}]},{"tag":"p","style":{"display":"flex","flexWrap":"wrap","alignItems":"center","justifyContent":"space-between","gap":"4px 8px"},"children":[{"text":"Date of birth","style":{"fontWeight":700,"color":"#14323F"}},{"field":"dob"},{"text":"Gender","style":{"fontWeight":700,"color":"#14323F"}},{"field":"gender"}]},{"tag":"p","style":{"display":"flex","flexWrap":"wrap","alignItems":"center","justifyContent":"space-between","gap":"4px 8px"},"children":[{"text":"Phone","style":{"fontWeight":700,"color":"#14323F"}},{"field":"phone"},{"text":"Email","style":{"fontWeight":700,"color":"#14323F"}},{"field":"email"}]},{"tag":"p","children":[{"text":"Home address","style":{"fontWeight":700,"color":"#14323F"}}]},{"tag":"p","children":[{"field":"address","style":{"width":"100%"}}]}]}'::jsonb,
    '[{"id":"fld-firstName","name":"firstName","label":"First name","type":"Input","required":true,"config":{"format":"Plain","maxLength":50},"children":[]},{"id":"fld-lastName","name":"lastName","label":"Last name","type":"Input","required":true,"config":{"format":"Plain","maxLength":50},"children":[]},{"id":"fld-dob","name":"dob","label":"Date of birth","type":"Date","required":true,"config":{},"children":[]},{"id":"fld-gender","name":"gender","label":"Gender","type":"Dropdown","required":false,"config":{"options":[{"id":"opt-male","label":"Male"},{"id":"opt-female","label":"Female"},{"id":"opt-other","label":"Other"},{"id":"opt-na","label":"Prefer not to say"}]},"children":[]},{"id":"fld-phone","name":"phone","label":"Phone","type":"Input","required":false,"config":{"format":"Plain","maxLength":20},"children":[]},{"id":"fld-email","name":"email","label":"Email","type":"Input","required":false,"config":{"format":"Plain","maxLength":100},"children":[]},{"id":"fld-address","name":"address","label":"Home address","type":"Input","required":false,"config":{"format":"TextArea","maxLength":300},"children":[]}]'::jsonb,
    NULL, now())
ON CONFLICT (id) DO NOTHING;
INSERT INTO saved_components (id, workspace_id, is_global, name, content, fields, created_by, created_at) VALUES (
    '6f1c2a10-0004-4c6e-9a51-000000000004', NULL, TRUE, 'Medical history checklist',
    '{"blocks":[{"tag":"h3","style":{"border":"1px solid #C9DFE8","backgroundColor":"#E8F2F6","padding":"4px 8px"},"children":[{"text":"Medical history","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"18px"}}]},{"tag":"p","children":[{"text":"Tick every condition that applies to you and add the year you were diagnosed.","style":{"color":"#6B7C87","fontSize":"13px"}}]},{"tag":"p","children":[{"field":"history","style":{"width":"100%"}}]},{"tag":"p","children":[{"text":"Current medications","style":{"fontWeight":700,"color":"#14323F"}},{"text":" (include doses)","style":{"color":"#6B7C87","fontSize":"12px"}}]},{"tag":"p","children":[{"field":"medications","style":{"width":"100%"}}]}]}'::jsonb,
    '[{"id":"fld-history","name":"history","label":"Medical history","type":"Table","required":false,"config":{"columns":[{"id":"col-yes","label":"Yes","type":"Checkbox"},{"id":"col-since","label":"Since","type":"Date"},{"id":"col-notes","label":"Notes","type":"Text"}],"rowLabels":["Diabetes","High blood pressure","Heart disease","Asthma","Allergies"],"allowAddRows":true},"children":[]},{"id":"fld-medications","name":"medications","label":"Current medications","type":"Input","required":false,"config":{"format":"TextArea","maxLength":500},"children":[]}]'::jsonb,
    NULL, now())
ON CONFLICT (id) DO NOTHING;
INSERT INTO saved_components (id, workspace_id, is_global, name, content, fields, created_by, created_at) VALUES (
    '6f1c2a10-0005-4c6e-9a51-000000000005', NULL, TRUE, 'Consent and signature',
    '{"blocks":[{"tag":"h3","style":{"border":"1px solid #C9DFE8","backgroundColor":"#E8F2F6","padding":"4px 8px"},"children":[{"text":"Consent","style":{"fontWeight":700,"color":"#2B6F8C","fontSize":"18px"}}]},{"tag":"blockquote","children":[{"text":"I confirm that the information provided is accurate and I consent to treatment and to the use of my details for care and billing purposes.","style":{"fontSize":"13px","color":"#33434d"}}]},{"tag":"p","children":[{"field":"agree"},{"text":" I have read and agree to the above.","style":{"fontWeight":700}}]},{"tag":"p","style":{"display":"flex","flexWrap":"wrap","alignItems":"center","justifyContent":"space-between","gap":"4px 8px"},"children":[{"text":"Signature","style":{"fontWeight":700,"color":"#14323F"}},{"field":"signature"},{"text":"Date","style":{"fontWeight":700,"color":"#14323F"}},{"field":"signedOn"}]}]}'::jsonb,
    '[{"id":"fld-agree","name":"agree","label":"I agree","type":"Checkbox","required":true,"config":{},"children":[]},{"id":"fld-signature","name":"signature","label":"Signature","type":"Signature","required":true,"config":{},"children":[]},{"id":"fld-signedOn","name":"signedOn","label":"Date","type":"Date","required":true,"config":{},"children":[]}]'::jsonb,
    NULL, now())
ON CONFLICT (id) DO NOTHING;
--rollback DELETE FROM saved_components WHERE id IN ('6f1c2a10-0001-4c6e-9a51-000000000001', '6f1c2a10-0002-4c6e-9a51-000000000002', '6f1c2a10-0003-4c6e-9a51-000000000003', '6f1c2a10-0004-4c6e-9a51-000000000004', '6f1c2a10-0005-4c6e-9a51-000000000005');
