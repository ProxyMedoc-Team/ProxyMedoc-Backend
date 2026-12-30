--liquibase formatted sql

--changeset proxymedoc:bloc6-audit-01
--comment: Socle AUD-01 : métadonnées allowlistées (dont IP et application), chaînage SHA-256 et journal append-only.

CREATE TABLE journal_audit (
    id                   UUID         PRIMARY KEY,
    -- Ordre de la chaîne : attribué à l'insertion, sous le verrou de journal_audit_chaine (AUD-02).
    rang                 BIGINT       GENERATED ALWAYS AS IDENTITY UNIQUE,
    acteur_id            VARCHAR(128) NOT NULL,
    role                 VARCHAR(60)  NOT NULL,
    contexte_type        VARCHAR(60),
    contexte_id          VARCHAR(128),
    objet_type           VARCHAR(60)  NOT NULL,
    objet_id             VARCHAR(128) NOT NULL,
    action               VARCHAR(60)  NOT NULL,
    ancien_statut        VARCHAR(60),
    nouveau_statut       VARCHAR(60),
    date_utc             TIMESTAMPTZ  NOT NULL,
    correlation_id       UUID         NOT NULL,
    ip                   VARCHAR(45),
    application          VARCHAR(60),
    empreinte_precedente VARCHAR(64)  NOT NULL CHECK (length(empreinte_precedente) = 64),
    empreinte            VARCHAR(64)  NOT NULL CHECK (length(empreinte) = 64),
    CHECK (acteur_id ~ '^[0-9]{1,20}$' OR acteur_id ~* '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'),
    CHECK (contexte_id IS NULL OR contexte_id ~ '^[0-9]{1,20}$'
        OR contexte_id ~* '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'),
    CHECK (objet_id ~ '^[0-9]{1,20}$' OR objet_id ~* '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'),
    CHECK (role ~ '^[A-Z][A-Z0-9._:-]{0,59}$'),
    CHECK (contexte_type IS NULL OR contexte_type ~ '^[A-Z][A-Z0-9._:-]{0,59}$'),
    CHECK (objet_type ~ '^[A-Z][A-Z0-9._:-]{0,59}$'),
    CHECK (action ~ '^[A-Z][A-Z0-9._:-]{0,59}$'),
    CHECK (ancien_statut IS NULL OR ancien_statut ~ '^[A-Z][A-Z0-9._:-]{0,59}$'),
    CHECK (nouveau_statut IS NULL OR nouveau_statut ~ '^[A-Z][A-Z0-9._:-]{0,59}$'),
    CHECK (ip IS NULL OR ip ~ '^[0-9a-fA-F.:]{2,45}$'),
    CHECK (application IS NULL OR application ~ '^[a-z0-9][a-z0-9._-]{0,59}$'),
    CHECK ((contexte_type IS NULL) = (contexte_id IS NULL))
);

CREATE INDEX idx_journal_audit_acteur_date ON journal_audit (acteur_id, date_utc DESC);
CREATE INDEX idx_journal_audit_objet_date ON journal_audit (objet_type, objet_id, date_utc DESC);
CREATE INDEX idx_journal_audit_correlation ON journal_audit (correlation_id);
CREATE INDEX idx_journal_audit_contexte_date ON journal_audit (contexte_type, contexte_id, date_utc DESC);

CREATE TABLE journal_audit_chaine (
    singleton          BOOLEAN     PRIMARY KEY DEFAULT TRUE CHECK (singleton),
    derniere_empreinte VARCHAR(64) NOT NULL CHECK (length(derniere_empreinte) = 64)
);

INSERT INTO journal_audit_chaine (singleton, derniere_empreinte)
VALUES (TRUE, repeat('0', 64));

--changeset proxymedoc:bloc6-audit-trigger-function splitStatements:false
CREATE FUNCTION refuser_modification_journal_audit()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'journal_audit est append-only'
        USING ERRCODE = '55000';
END;
$$;

--changeset proxymedoc:bloc6-audit-trigger-rows
CREATE TRIGGER journal_audit_sans_update_delete
BEFORE UPDATE OR DELETE ON journal_audit
FOR EACH ROW EXECUTE FUNCTION refuser_modification_journal_audit();

CREATE TRIGGER journal_audit_sans_truncate
BEFORE TRUNCATE ON journal_audit
FOR EACH STATEMENT EXECUTE FUNCTION refuser_modification_journal_audit();
