-- Conector remoto con OAuth 2.1 (encargo 35, D-134). Solo se guardan las huellas (SHA-256) de códigos y tokens.
-- Como access_key, se resuelven antes de que haya ámbito: sin RLS. La API comprueba en cada llamada que la clave
-- sigue sin retirar y que la persona sigue trabajando en esa empresa.
CREATE TABLE oauth_grant (
    id            uuid PRIMARY KEY,
    access_key_id uuid NOT NULL REFERENCES access_key (id),
    client_id     text NOT NULL,
    resource      text NOT NULL,
    created_at    timestamptz NOT NULL,
    revoked_at    timestamptz
);
CREATE INDEX oauth_grant_key_idx ON oauth_grant (access_key_id);

CREATE TABLE oauth_code (
    id             uuid PRIMARY KEY,
    code_hash      text NOT NULL UNIQUE,
    access_key_id  uuid NOT NULL REFERENCES access_key (id),
    client_id      text NOT NULL,
    redirect_uri   text NOT NULL,
    code_challenge text NOT NULL,
    resource       text NOT NULL,
    expires_at     timestamptz NOT NULL,
    used_at        timestamptz,
    grant_id       uuid REFERENCES oauth_grant (id)
);

CREATE TABLE oauth_token (
    id         uuid PRIMARY KEY,
    grant_id   uuid NOT NULL REFERENCES oauth_grant (id),
    kind       text NOT NULL CHECK (kind IN ('ACCESS', 'REFRESH')),
    token_hash text NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz
);
CREATE INDEX oauth_token_grant_idx ON oauth_token (grant_id);

REVOKE ALL ON oauth_grant, oauth_code, oauth_token FROM PUBLIC, odin_app;
GRANT SELECT, INSERT, UPDATE ON oauth_grant, oauth_code, oauth_token TO odin_app;
