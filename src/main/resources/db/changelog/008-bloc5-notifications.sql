--liquibase formatted sql

--changeset proxymedoc:bloc5-outbox
--comment: Bloc 5 (NOT-01) : événements enregistrés dans la transaction de l'action (outbox), distribués après validation.

-- Un bloc publie un événement : la ligne est écrite dans la même transaction que l'action. Si
-- l'action est annulée, l'événement disparaît avec elle ; aucune notification ne part.
CREATE TABLE IF NOT EXISTS evenement_sortant (
    id              BIGSERIAL PRIMARY KEY,
    type            VARCHAR(60)   NOT NULL,
    charge          JSONB         NOT NULL,
    cree_le         TIMESTAMP     NOT NULL DEFAULT now(),
    -- Distribution réussie.
    traite_le       TIMESTAMP,
    -- Abandon après le nombre maximal de tentatives (consigné, à examiner).
    echoue_le       TIMESTAMP,
    tentatives      INTEGER       NOT NULL DEFAULT 0,
    prochain_essai  TIMESTAMP     NOT NULL DEFAULT now(),
    derniere_erreur VARCHAR(1000)
);
CREATE INDEX IF NOT EXISTS idx_evenement_a_traiter ON evenement_sortant (prochain_essai, id)
    WHERE traite_le IS NULL AND echoue_le IS NULL;

-- Idempotence de l'envoi local : une même notification (événement + destinataire) n'est
-- enregistrée qu'une fois, même si la distribution est rejouée après une panne.
ALTER TABLE notification ADD COLUMN IF NOT EXISTS cle VARCHAR(100);
CREATE UNIQUE INDEX IF NOT EXISTS uq_notification_cle ON notification (cle) WHERE cle IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_notification_boite ON notification (destinataire_id, date_envoi DESC, id DESC);

--changeset proxymedoc:bloc5-alertes
--comment: Bloc 5 (NOT-04) : alerte « de nouveau disponible » d'un patient pour un produit dans une zone.

-- Le produit est désigné par sa clé normalisée (CleProduit : dénomination, dosage, forme), faute
-- de référentiel commun. L'alerte vaut 30 jours, ne réserve rien et ne se déclenche qu'une fois.
CREATE TABLE IF NOT EXISTS alerte_disponibilite (
    id             BIGSERIAL PRIMARY KEY,
    patient_id     BIGINT           NOT NULL REFERENCES utilisateur (id),
    denomination   VARCHAR(255)     NOT NULL,
    dosage         VARCHAR(100)     NOT NULL DEFAULT '',
    forme          VARCHAR(100)     NOT NULL DEFAULT '',
    libelle        VARCHAR(255)     NOT NULL,
    latitude       DOUBLE PRECISION NOT NULL,
    longitude      DOUBLE PRECISION NOT NULL,
    rayon_km       DOUBLE PRECISION NOT NULL,
    cree_le        TIMESTAMP        NOT NULL,
    expire_le      TIMESTAMP        NOT NULL,
    declenchee_le  TIMESTAMP,
    -- Officine où le produit est revenu (pour l'affichage), une fois déclenchée.
    pharmacie_id   BIGINT           REFERENCES pharmacie (id),
    supprimee_le   TIMESTAMP,
    CONSTRAINT ck_alerte_rayon CHECK (rayon_km > 0 AND rayon_km <= 20)
);
-- Pas de doublon : une seule alerte en attente par patient et par produit. L'expiration est
-- vérifiée par l'application (now() n'est pas autorisé dans un index).
CREATE UNIQUE INDEX IF NOT EXISTS uq_alerte_en_attente ON alerte_disponibilite (patient_id, denomination, dosage, forme)
    WHERE declenchee_le IS NULL AND supprimee_le IS NULL;
CREATE INDEX IF NOT EXISTS idx_alerte_produit ON alerte_disponibilite (denomination, dosage, forme)
    WHERE declenchee_le IS NULL AND supprimee_le IS NULL;

--changeset proxymedoc:bloc5-messages
--comment: Bloc 5 (MSG-01) : messages texte entre le patient et l'officine, rattachés à une réservation.

CREATE TABLE IF NOT EXISTS message_reservation (
    id              BIGSERIAL PRIMARY KEY,
    reservation_id  BIGINT        NOT NULL REFERENCES reservation (id),
    auteur_id       BIGINT        NOT NULL REFERENCES utilisateur (id),
    cote            VARCHAR(10)   NOT NULL,
    texte           VARCHAR(1000) NOT NULL,
    cree_le         TIMESTAMP     NOT NULL,
    CONSTRAINT ck_message_cote CHECK (cote IN ('PATIENT', 'OFFICINE'))
);
CREATE INDEX IF NOT EXISTS idx_message_reservation ON message_reservation (reservation_id, cree_le, id);
