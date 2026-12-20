--liquibase formatted sql

--changeset proxymedoc:bloc1-comptes
--comment: Bloc 1 (comptes, rôles et droits) : décisions d'agrément des officines, habilitations professionnelles, profil patient.

-- ---------------------------------------------------------------- Agrément des officines (PHA-02)
-- Dernière décision de l'administrateur : motif (rejet, suspension), date et auteur.
ALTER TABLE pharmacie ADD COLUMN IF NOT EXISTS motif_statut VARCHAR(255);
ALTER TABLE pharmacie ADD COLUMN IF NOT EXISTS statut_maj_le TIMESTAMP;
ALTER TABLE pharmacie ADD COLUMN IF NOT EXISTS statut_maj_par BIGINT REFERENCES utilisateur (id);
CREATE INDEX IF NOT EXISTS idx_pharmacie_statut_creation ON pharmacie (statut, date_creation, id);

-- ---------------------------------------------------------------- Demande d'officine (PHA-01)
-- Compte qui a demandé l'ouverture : il devient titulaire (rôle PHARMACIE) à la validation.
ALTER TABLE pharmacie ADD COLUMN IF NOT EXISTS demandeur_id BIGINT REFERENCES utilisateur (id);
CREATE INDEX IF NOT EXISTS idx_pharmacie_demandeur ON pharmacie (demandeur_id);

-- ---------------------------------------------------------------- Profil patient (IDN-03)
ALTER TABLE utilisateur ADD COLUMN IF NOT EXISTS date_naissance DATE;

-- ---------------------------------------------------------------- Habilitations (IDN-04, IDN-05)
-- Le rôle MEDECIN (ou PHARMACIE) ne suffit pas : il faut une habilitation validée et non expirée.
-- Une habilitation VALIDEE (ou SUSPENDUE) dont la date d'expiration est passée est expirée dès le
-- lendemain, même avant d'être enregistrée EXPIREE (ce qui a lieu quand une nouvelle demande la remplace).
CREATE TABLE habilitation (
    id               BIGSERIAL PRIMARY KEY,
    utilisateur_id   BIGINT NOT NULL REFERENCES utilisateur (id),
    type             VARCHAR(30) NOT NULL,
    numero           VARCHAR(100) NOT NULL,
    -- Références des pièces justificatives (une par ligne), stockées hors de la zone publique.
    pieces           TEXT NOT NULL,
    statut           VARCHAR(20) NOT NULL,
    motif            VARCHAR(255),
    date_expiration  DATE,
    date_demande     TIMESTAMP NOT NULL,
    date_decision    TIMESTAMP,
    decide_par       BIGINT REFERENCES utilisateur (id),
    CHECK (type IN ('MEDECIN', 'PHARMACIEN_TITULAIRE')),
    CHECK (statut IN ('DEMANDEE', 'VALIDEE', 'REJETEE', 'SUSPENDUE', 'EXPIREE')),
    CHECK (statut NOT IN ('VALIDEE', 'SUSPENDUE') OR date_expiration IS NOT NULL)
);
CREATE INDEX idx_habilitation_utilisateur ON habilitation (utilisateur_id, type, date_demande DESC);
CREATE INDEX idx_habilitation_statut ON habilitation (statut, date_demande);
-- Une seule demande en cours (DEMANDEE, VALIDEE ou SUSPENDUE) par personne et par type.
CREATE UNIQUE INDEX uq_habilitation_en_cours ON habilitation (utilisateur_id, type)
    WHERE statut IN ('DEMANDEE', 'VALIDEE', 'SUSPENDUE');
