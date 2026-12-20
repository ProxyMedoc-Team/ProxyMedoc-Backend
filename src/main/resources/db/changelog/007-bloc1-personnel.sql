--liquibase formatted sql

--changeset proxymedoc:bloc1-personnel
--comment: Bloc 1 (IDN-06, IDN-08) : personnel d'officine (titulaire, préparateur) et contexte actif du compte.

-- ---------------------------------------------------------------- Personnel d'officine (IDN-06)
-- Appartenance d'un compte à une officine. Le titulaire qui a ouvert l'officine reste porté par
-- utilisateur.pharmacie_id (rôle PHARMACIE) ; cette table contient le personnel invité.
-- L'invitation vise un email : le compte peut ne pas encore exister (utilisateur_id rempli à l'acceptation).
CREATE TABLE IF NOT EXISTS membre_officine (
    id              BIGSERIAL PRIMARY KEY,
    pharmacie_id    BIGINT       NOT NULL REFERENCES pharmacie (id),
    utilisateur_id  BIGINT       REFERENCES utilisateur (id),
    email           VARCHAR(255) NOT NULL,
    role            VARCHAR(20)  NOT NULL,
    statut          VARCHAR(20)  NOT NULL,
    invite_par      BIGINT       REFERENCES utilisateur (id),
    date_invitation TIMESTAMP    NOT NULL,
    date_reponse    TIMESTAMP,
    retire_par      BIGINT       REFERENCES utilisateur (id),
    date_retrait    TIMESTAMP,
    CONSTRAINT ck_membre_role CHECK (role IN ('TITULAIRE', 'PREPARATEUR')),
    CONSTRAINT ck_membre_statut CHECK (statut IN ('INVITE', 'ACTIF', 'REFUSE', 'ANNULE', 'RETIRE')),
    CONSTRAINT ck_membre_actif_compte CHECK (statut <> 'ACTIF' OR utilisateur_id IS NOT NULL)
);
-- Une seule invitation ou appartenance en cours par officine et par email.
CREATE UNIQUE INDEX IF NOT EXISTS uq_membre_en_cours ON membre_officine (pharmacie_id, email)
    WHERE statut IN ('INVITE', 'ACTIF');
CREATE INDEX IF NOT EXISTS idx_membre_utilisateur ON membre_officine (utilisateur_id, statut);
CREATE INDEX IF NOT EXISTS idx_membre_email ON membre_officine (email, statut);

-- ---------------------------------------------------------------- Contexte actif (IDN-08)
-- NULL : contexte par défaut du compte ; 'PATIENT' ; 'OFFICINE:<id>'.
ALTER TABLE utilisateur ADD COLUMN IF NOT EXISTS contexte_actif VARCHAR(32);
