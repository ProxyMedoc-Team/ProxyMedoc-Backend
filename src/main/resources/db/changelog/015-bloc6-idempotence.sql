--liquibase formatted sql

--changeset proxymedoc:bloc6-idempotence-01
--comment: AUD-04 : réponses mémorisées par (utilisateur, Idempotency-Key) pendant 24 h.

CREATE TABLE idempotence (
    utilisateur_id BIGINT       NOT NULL,
    cle            VARCHAR(100) NOT NULL,
    methode        VARCHAR(10)  NOT NULL,
    chemin         VARCHAR(500) NOT NULL,
    statut         VARCHAR(10)  NOT NULL CHECK (statut IN ('EN_COURS', 'TERMINEE')),
    code_http      INTEGER,
    type_contenu   VARCHAR(200),
    corps          BYTEA,
    cree_le        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (utilisateur_id, cle),
    CHECK (statut = 'EN_COURS' OR code_http IS NOT NULL)
);

CREATE INDEX idx_idempotence_cree_le ON idempotence (cree_le);
