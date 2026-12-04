-- Clasificación de la primera carga (encargo 37): cuándo empezó la pasada en curso y, si falló, cuándo y por qué. Un
-- lote con fallo sigue en lectura y no se clasifica hasta que el administrador lo reintenta; una marca de inicio que
-- sobrevive a un reinicio es una clasificación cortada (INTERRUPTED).
ALTER TABLE intake_batch ADD COLUMN classification_started_at timestamptz NULL;
ALTER TABLE intake_batch ADD COLUMN classification_failed_at timestamptz NULL;
ALTER TABLE intake_batch ADD COLUMN classification_failure text NULL;
ALTER TABLE intake_batch ADD CONSTRAINT intake_batch_classification_failure_kind
    CHECK (classification_failure IN ('OUT_OF_MEMORY', 'INTERRUPTED', 'ERROR'));
ALTER TABLE intake_batch ADD CONSTRAINT intake_batch_classification_failure_with_time
    CHECK ((classification_failed_at IS NULL) = (classification_failure IS NULL));
