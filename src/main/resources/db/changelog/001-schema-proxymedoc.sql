--liquibase formatted sql

--changeset proxymedoc:001-schema
--comment: Schéma ProxyMédoc (porté depuis l'ancienne base MySQL). L'identité est gérée par le Kernel AUTH.

CREATE TABLE pharmacie (
    id                BIGSERIAL PRIMARY KEY,
    organisation_id   UUID,
    nom               VARCHAR(500) NOT NULL,
    adresse           VARCHAR(1000),
    rue               VARCHAR(255),
    quartier          VARCHAR(150),
    ville             VARCHAR(150),
    point_repere      VARCHAR(255),
    latitude          DOUBLE PRECISION,
    longitude         DOUBLE PRECISION,
    telephone         VARCHAR(50),
    statut            VARCHAR(30) NOT NULL DEFAULT 'EN_ATTENTE',
    horaires          TEXT,
    est_de_garde      BOOLEAN NOT NULL DEFAULT FALSE,
    numero_licence    VARCHAR(200),
    photo1_url        VARCHAR(1000),
    photo2_url        VARCHAR(1000),
    photo3_url        VARCHAR(1000),
    fichier_rc        VARCHAR(1000),
    agrement_minsante VARCHAR(1000),
    score_ia          INTEGER,
    contact           VARCHAR(500),
    date_creation     TIMESTAMP
);
CREATE INDEX idx_pharmacie_statut ON pharmacie (statut);

CREATE TABLE utilisateur (
    id               BIGSERIAL PRIMARY KEY,
    kernel_subject   VARCHAR(255) NOT NULL UNIQUE,
    email            VARCHAR(255) NOT NULL UNIQUE,
    nom              VARCHAR(255),
    prenom           VARCHAR(255),
    telephone        VARCHAR(50),
    role             VARCHAR(30) NOT NULL,
    pharmacie_id     BIGINT REFERENCES pharmacie (id),
    date_inscription DATE
);
CREATE INDEX idx_utilisateur_pharmacie ON utilisateur (pharmacie_id);

CREATE TABLE medicament (
    id                BIGSERIAL PRIMARY KEY,
    pharmacie_id      BIGINT REFERENCES pharmacie (id),
    denomination      VARCHAR(255) NOT NULL,
    categorie         VARCHAR(255),
    description       VARCHAR(2000),
    forme_galenique   VARCHAR(255),
    dosage            VARCHAR(255),
    exige_ordonnance  BOOLEAN NOT NULL DEFAULT FALSE,
    image_url         VARCHAR(1000),
    notice_url        VARCHAR(1000)
);
CREATE INDEX idx_medicament_pharmacie ON medicament (pharmacie_id);

CREATE TABLE stock (
    id                  BIGSERIAL PRIMARY KEY,
    medicament_id       BIGINT NOT NULL REFERENCES medicament (id),
    pharmacie_id        BIGINT NOT NULL REFERENCES pharmacie (id),
    quantite_disponible INTEGER NOT NULL DEFAULT 0,
    seuil_alerte        INTEGER NOT NULL DEFAULT 0,
    prix_unitaire       DOUBLE PRECISION NOT NULL DEFAULT 0,
    date_maj            DATE,
    CONSTRAINT uk_stock_medicament_pharmacie UNIQUE (medicament_id, pharmacie_id)
);
CREATE INDEX idx_stock_pharmacie ON stock (pharmacie_id);

CREATE TABLE reservation (
    id               BIGSERIAL PRIMARY KEY,
    patient_id       BIGINT NOT NULL REFERENCES utilisateur (id),
    medicament_id    BIGINT NOT NULL REFERENCES medicament (id),
    pharmacie_id     BIGINT NOT NULL REFERENCES pharmacie (id),
    quantite         INTEGER NOT NULL DEFAULT 1,
    date_reservation DATE NOT NULL,
    date_expiration  DATE,
    statut           VARCHAR(30) NOT NULL,
    motif_refus      VARCHAR(255)
);
CREATE INDEX idx_reservation_patient ON reservation (patient_id);
CREATE INDEX idx_reservation_pharmacie ON reservation (pharmacie_id);
CREATE INDEX idx_reservation_statut_expiration ON reservation (statut, date_expiration);

CREATE TABLE ordonnance (
    id                    BIGSERIAL PRIMARY KEY,
    patient_id            BIGINT NOT NULL REFERENCES utilisateur (id),
    pharmacie_id          BIGINT NOT NULL REFERENCES pharmacie (id),
    fichier_url           VARCHAR(1000),
    commentaire_pharmacie TEXT,
    date_envoi            TIMESTAMP NOT NULL,
    statut                VARCHAR(30) NOT NULL
);
CREATE INDEX idx_ordonnance_patient ON ordonnance (patient_id);
CREATE INDEX idx_ordonnance_pharmacie ON ordonnance (pharmacie_id);

CREATE TABLE notification (
    id              BIGSERIAL PRIMARY KEY,
    destinataire_id BIGINT NOT NULL REFERENCES utilisateur (id),
    type            VARCHAR(30) NOT NULL,
    message         VARCHAR(2000),
    date_envoi      TIMESTAMP NOT NULL,
    est_lue         BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_notification_destinataire ON notification (destinataire_id, est_lue);

CREATE TABLE recherche (
    id               BIGSERIAL PRIMARY KEY,
    terme            VARCHAR(255) NOT NULL,
    date_recherche   TIMESTAMP NOT NULL,
    utilisateur_id   BIGINT,
    nombre_resultats INTEGER
);
CREATE INDEX idx_recherche_date ON recherche (date_recherche);

--changeset proxymedoc:002-comptes-dev
--comment: Comptes du mode développement (app.dev-auth.enabled), utilisés seulement tant que la clé Kernel n'est pas disponible.
CREATE TABLE compte_dev (
    email             VARCHAR(255) PRIMARY KEY,
    subject           VARCHAR(255) NOT NULL UNIQUE,
    mot_de_passe_hash VARCHAR(255) NOT NULL,
    date_creation     TIMESTAMP NOT NULL
);
