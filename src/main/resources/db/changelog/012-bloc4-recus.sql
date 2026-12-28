--liquibase formatted sql

--changeset proxymedoc:bloc4-recus
--comment: REG-01 / REG-02 : reçus et leurs lignes. Un reçu corrigé est annulé puis remplacé.
CREATE TABLE recu (
    id                BIGSERIAL PRIMARY KEY,
    numero            VARCHAR(30) NOT NULL UNIQUE,
    reservation_id    BIGINT NOT NULL REFERENCES reservation (id),
    pharmacie_id      BIGINT NOT NULL REFERENCES pharmacie (id),
    pharmacie_nom     VARCHAR(255) NOT NULL,
    patient_id        BIGINT NOT NULL REFERENCES utilisateur (id),
    code_ordonnance   VARCHAR(30),
    montant           BIGINT NOT NULL CHECK (montant >= 0),
    mode_reglement    VARCHAR(20) NOT NULL,
    reference         VARCHAR(100),
    encaisse_par      BIGINT NOT NULL REFERENCES utilisateur (id),
    emis_le           TIMESTAMP NOT NULL DEFAULT now(),
    annule_le         TIMESTAMP,
    motif_annulation  VARCHAR(255),
    remplace_recu_id  BIGINT REFERENCES recu (id)
);
CREATE UNIQUE INDEX uk_recu_actif ON recu (reservation_id) WHERE annule_le IS NULL;

CREATE TABLE recu_ligne (
    id             BIGSERIAL PRIMARY KEY,
    recu_id        BIGINT NOT NULL REFERENCES recu (id),
    produit        VARCHAR(255) NOT NULL,
    quantite       INTEGER NOT NULL CHECK (quantite > 0),
    prix_unitaire  BIGINT NOT NULL CHECK (prix_unitaire >= 0)
);
