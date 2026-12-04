-- Primera carga (encargo 39): lo que la clasificación deja de cada documento, nunca su texto. La fila es la marca de
-- «ya clasificado»: un documento READY y pendiente sin ella es tardío (un escaneo leído después de clasificar) y la
-- pasada tardía lo clasifica leyendo solo él y sus parejas. project_group: el proyecto propuesto único, '' sin ninguna
-- propuesta de proyecto, NULL si es ambiguo. min_hash: la firma de duplicados, 64 long.
CREATE TABLE intake_classified_document (
    document_id     uuid PRIMARY KEY,
    company_id      uuid NOT NULL REFERENCES company (id),
    intake_batch_id uuid NOT NULL,
    project_group   text NULL,
    case_number     text NULL,
    scan            boolean NOT NULL,
    min_hash        bytea NULL CHECK (min_hash IS NULL OR octet_length(min_hash) = 512),
    own_policy      text NULL,
    replaced_policy text NULL,
    FOREIGN KEY (document_id, company_id) REFERENCES document (id, company_id),
    FOREIGN KEY (intake_batch_id, company_id) REFERENCES intake_batch (id, company_id)
);
CREATE INDEX intake_classified_document_batch_idx ON intake_classified_document (intake_batch_id);

GRANT SELECT, INSERT ON intake_classified_document TO odin_app;

-- Como las propuestas: solo la bandeja (app.include_intake) y solo de documentos que quien mira ve.
ALTER TABLE intake_classified_document ENABLE ROW LEVEL SECURITY;
CREATE POLICY intake_classified_document_scope ON intake_classified_document
    USING ((current_setting('app.group_scope', true) = 'on' OR company_id = ANY (string_to_array(nullif(current_setting('app.company_ids', true), ''), ',')::uuid[]))
        AND current_setting('app.include_intake', true) = 'on'
        AND EXISTS (SELECT 1 FROM document d WHERE d.id = intake_classified_document.document_id));
