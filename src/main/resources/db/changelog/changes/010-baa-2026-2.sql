--liquibase formatted sql

--changeset workspace-design:017-baa-2026-2
--preconditions onFail:MARK_RAN
--precondition-sql-check expectedResult:0 SELECT count(*) FROM baa_documents WHERE version = '2026.2'
UPDATE baa_documents
   SET is_current = FALSE
 WHERE is_current;
INSERT INTO baa_documents (version, content_hash, content_url, effective_from, is_current)
VALUES ('2026.2',
        '55764146c951ea7562133b855a734e8e614d64ef97e5e22e7cbae10448bd0a6b',
        'https://myca-public-assests.s3.us-east-1.amazonaws.com/legal/baa-2026.2.pdf',
        now(),
        TRUE);
--rollback DELETE FROM baa_documents WHERE version = '2026.2';
--rollback UPDATE baa_documents SET is_current = TRUE WHERE version = '2026.1';
