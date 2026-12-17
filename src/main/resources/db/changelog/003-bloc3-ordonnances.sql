--liquibase formatted sql

--changeset proxymedoc:004-prix-xaf-entiers
--comment: Montants en francs CFA entiers (document des fonctionnalités, principes généraux).
ALTER TABLE stock ALTER COLUMN prix_unitaire DROP DEFAULT;
ALTER TABLE stock ALTER COLUMN prix_unitaire TYPE INTEGER USING ROUND(prix_unitaire)::INTEGER;
ALTER TABLE stock ALTER COLUMN prix_unitaire SET DEFAULT 0;
ALTER TABLE stock ADD CONSTRAINT ck_stock_prix_positif CHECK (prix_unitaire >= 0);

--changeset proxymedoc:005-prescriptions
--comment: Bloc 3 : ordonnances numériques (ORD), lignes et suivi des quantités (ORD-07), partages (PAR).
CREATE SEQUENCE prescription_code_seq START WITH 1;

CREATE TABLE prescription (
    id               UUID PRIMARY KEY,
    code             VARCHAR(30) UNIQUE,
    medecin_id       BIGINT NOT NULL REFERENCES utilisateur (id),
    patient_id       BIGINT NOT NULL REFERENCES utilisateur (id),
    statut           VARCHAR(30) NOT NULL,
    date_creation    TIMESTAMP NOT NULL,
    date_emission    TIMESTAMP,
    date_expiration  DATE,
    empreinte        VARCHAR(64),
    motif_annulation VARCHAR(500),
    version          BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_prescription_statut CHECK (statut IN ('BROUILLON', 'EMISE', 'ANNULEE', 'EXPIREE')),
    CONSTRAINT ck_prescription_emise CHECK (statut = 'BROUILLON'
        OR (code IS NOT NULL AND date_emission IS NOT NULL AND date_expiration IS NOT NULL AND empreinte IS NOT NULL))
);
CREATE INDEX idx_prescription_medecin ON prescription (medecin_id, date_creation DESC);
CREATE INDEX idx_prescription_patient ON prescription (patient_id, date_creation DESC);
CREATE INDEX idx_prescription_expiration ON prescription (statut, date_expiration);

CREATE TABLE ligne_prescription (
    id                 BIGSERIAL PRIMARY KEY,
    prescription_id    UUID NOT NULL REFERENCES prescription (id) ON DELETE CASCADE,
    ordre              INTEGER NOT NULL,
    referentiel_id     BIGINT NOT NULL,
    denomination       VARCHAR(255) NOT NULL,
    forme              VARCHAR(255),
    dosage             VARCHAR(255),
    posologie          VARCHAR(500) NOT NULL,
    duree              VARCHAR(100),
    quantite_prescrite INTEGER NOT NULL,
    unite              VARCHAR(30) NOT NULL,
    quantite_engagee   INTEGER NOT NULL DEFAULT 0,
    quantite_delivree  INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT uk_ligne_prescription_ordre UNIQUE (prescription_id, ordre),
    CONSTRAINT ck_ligne_quantites CHECK (quantite_prescrite > 0 AND quantite_engagee >= 0 AND quantite_delivree >= 0),
    -- Invariant I2 : jamais plus que le prescrit, même avec plusieurs officines.
    CONSTRAINT ck_ligne_reliquat CHECK (quantite_engagee + quantite_delivree <= quantite_prescrite)
);

CREATE TABLE engagement_ligne (
    ligne_id          BIGINT NOT NULL REFERENCES ligne_prescription (id),
    pharmacie_id      BIGINT NOT NULL REFERENCES pharmacie (id),
    quantite_engagee  INTEGER NOT NULL DEFAULT 0,
    quantite_delivree INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (ligne_id, pharmacie_id),
    CONSTRAINT ck_engagement_positif CHECK (quantite_engagee >= 0 AND quantite_delivree >= 0)
);
CREATE INDEX idx_engagement_pharmacie ON engagement_ligne (pharmacie_id);

CREATE TABLE partage_prescription (
    id              BIGSERIAL PRIMARY KEY,
    prescription_id UUID NOT NULL REFERENCES prescription (id) ON DELETE CASCADE,
    pharmacie_id    BIGINT NOT NULL REFERENCES pharmacie (id),
    statut          VARCHAR(30) NOT NULL,
    date_debut      TIMESTAMP NOT NULL,
    date_fin        TIMESTAMP,
    version         BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_partage_statut CHECK (statut IN ('ACTIF', 'REVOQUE', 'TERMINE'))
);
-- Invariant I5 : au plus un partage actif par prescription.
CREATE UNIQUE INDEX uk_partage_un_seul_actif ON partage_prescription (prescription_id) WHERE statut = 'ACTIF';
CREATE INDEX idx_partage_pharmacie_actif ON partage_prescription (pharmacie_id) WHERE statut = 'ACTIF';

--changeset proxymedoc:006-ordonnance-papier-verification
--comment: Bloc 3 : empreinte et suspicion de doublon (PAP-01), vérification par le pharmacien (PAP-02).
ALTER TABLE ordonnance ADD COLUMN empreinte VARCHAR(64);
ALTER TABLE ordonnance ADD COLUMN doublon_suspect BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE ordonnance ADD COLUMN resultat_verification VARCHAR(30);
ALTER TABLE ordonnance ADD COLUMN motif_verification VARCHAR(500);
ALTER TABLE ordonnance ADD COLUMN verificateur_id BIGINT REFERENCES utilisateur (id);
ALTER TABLE ordonnance ADD COLUMN date_verification TIMESTAMP;
ALTER TABLE ordonnance ADD CONSTRAINT ck_ordonnance_verification
    CHECK (resultat_verification IS NULL OR resultat_verification IN ('CONFORME', 'NON_CONFORME', 'NON_VERIFIABLE'));
CREATE INDEX idx_ordonnance_empreinte ON ordonnance (empreinte);
