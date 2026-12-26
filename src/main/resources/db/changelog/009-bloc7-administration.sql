--liquibase formatted sql

--changeset proxymedoc:bloc7-effacement
--comment: Bloc 7 (CNF-02) : demandes d'effacement des patients et marqueur de compte anonymisé.

-- Compte anonymisé : identité effacée, plus aucune action possible. Ordonnances, réservations et
-- reçus restent rattachés à ce compte (traçabilité pharmaceutique).
ALTER TABLE utilisateur ADD COLUMN IF NOT EXISTS anonymise_le TIMESTAMP;

CREATE TABLE IF NOT EXISTS demande_effacement (
    id              BIGSERIAL PRIMARY KEY,
    patient_id      BIGINT        NOT NULL REFERENCES utilisateur (id),
    statut          VARCHAR(20)   NOT NULL,
    motif_demande   VARCHAR(1000),
    cree_le         TIMESTAMP     NOT NULL,
    decide_par      BIGINT        REFERENCES utilisateur (id),
    decide_le       TIMESTAMP,
    motif_decision  VARCHAR(1000),
    CONSTRAINT ck_effacement_statut CHECK (statut IN ('EN_ATTENTE', 'ACCEPTEE', 'REFUSEE')),
    CONSTRAINT ck_effacement_decision CHECK (statut = 'EN_ATTENTE'
        OR (decide_par IS NOT NULL AND decide_le IS NOT NULL AND motif_decision IS NOT NULL))
);
-- Une seule demande en attente par patient.
CREATE UNIQUE INDEX IF NOT EXISTS uq_effacement_en_attente ON demande_effacement (patient_id)
    WHERE statut = 'EN_ATTENTE';
CREATE INDEX IF NOT EXISTS idx_effacement_statut ON demande_effacement (statut, cree_le);

--changeset proxymedoc:bloc7-signalements
--comment: Bloc 7 (SIG-01) : signalements d'erreur (prix, stock, horaires) d'un patient à une officine.

CREATE TABLE IF NOT EXISTS signalement (
    id            BIGSERIAL PRIMARY KEY,
    patient_id    BIGINT        NOT NULL REFERENCES utilisateur (id),
    pharmacie_id  BIGINT        NOT NULL REFERENCES pharmacie (id),
    type          VARCHAR(20)   NOT NULL,
    -- Offre visée : l'identifiant public d'une offre est celui du médicament du catalogue de l'officine.
    offre_id      BIGINT        REFERENCES medicament (id),
    message       VARCHAR(1000) NOT NULL,
    statut        VARCHAR(20)   NOT NULL,
    cree_le       TIMESTAMP     NOT NULL,
    reponse       VARCHAR(1000),
    traite_par    BIGINT        REFERENCES utilisateur (id),
    traite_le     TIMESTAMP,
    CONSTRAINT ck_signalement_type CHECK (type IN ('PRIX', 'STOCK', 'HORAIRES')),
    CONSTRAINT ck_signalement_statut CHECK (statut IN ('OUVERT', 'TRAITE')),
    CONSTRAINT ck_signalement_traite CHECK (statut = 'OUVERT'
        OR (reponse IS NOT NULL AND traite_par IS NOT NULL AND traite_le IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_signalement_officine ON signalement (pharmacie_id, statut, cree_le DESC);
CREATE INDEX IF NOT EXISTS idx_signalement_patient ON signalement (patient_id);
