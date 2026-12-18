--liquibase formatted sql

--changeset proxymedoc:007-ordonnances-remplacement-transcription
--comment: Bloc 3 P2 : correction d'une ordonnance (ORD-05) et transcription des ordonnances papier (PAP-03).
ALTER TABLE prescription DROP CONSTRAINT ck_prescription_statut;
ALTER TABLE prescription ADD CONSTRAINT ck_prescription_statut
    CHECK (statut IN ('BROUILLON', 'EMISE', 'ANNULEE', 'EXPIREE', 'REMPLACEE'));

-- ORD-05 : chaînage des versions (une version ne peut être corrigée qu'une fois).
ALTER TABLE prescription ADD COLUMN remplace_id UUID UNIQUE REFERENCES prescription (id);
ALTER TABLE prescription ADD COLUMN remplacee_par_id UUID UNIQUE REFERENCES prescription (id);
ALTER TABLE prescription ADD CONSTRAINT ck_prescription_remplacee
    CHECK ((statut = 'REMPLACEE') = (remplacee_par_id IS NOT NULL));

-- PAP-03 : une ordonnance numérisée n'a pas de médecin ni d'empreinte, mais une ordonnance papier
-- (transcrite une seule fois) et un transcripteur.
ALTER TABLE prescription ADD COLUMN origine VARCHAR(20) NOT NULL DEFAULT 'ELECTRONIQUE';
ALTER TABLE prescription ADD COLUMN ordonnance_papier_id BIGINT UNIQUE REFERENCES ordonnance (id);
ALTER TABLE prescription ADD COLUMN transcripteur_id BIGINT REFERENCES utilisateur (id);
ALTER TABLE prescription ALTER COLUMN medecin_id DROP NOT NULL;
ALTER TABLE prescription ADD CONSTRAINT ck_prescription_origine CHECK (
    (origine = 'ELECTRONIQUE' AND medecin_id IS NOT NULL AND ordonnance_papier_id IS NULL)
    OR (origine = 'NUMERISEE' AND medecin_id IS NULL AND ordonnance_papier_id IS NOT NULL
        AND transcripteur_id IS NOT NULL AND statut <> 'BROUILLON'));

ALTER TABLE prescription DROP CONSTRAINT ck_prescription_emise;
ALTER TABLE prescription ADD CONSTRAINT ck_prescription_emise CHECK (statut = 'BROUILLON'
    OR (code IS NOT NULL AND date_emission IS NOT NULL AND date_expiration IS NOT NULL
        AND (origine = 'NUMERISEE' OR empreinte IS NOT NULL)));
