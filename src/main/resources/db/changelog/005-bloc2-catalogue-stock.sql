--liquibase formatted sql

--changeset proxymedoc:bloc2-catalogue-stock
--comment: Bloc 2 (catalogue propre à chaque officine) : offres publiées/délivrables/désactivables, stock par mouvements, seuil, horaires et gardes.

-- ---------------------------------------------------------------- Offres (STK-01, STK-05)
-- Le catalogue reste propre à chaque officine : une ligne « stock » (médicament + officine) est l'offre.
ALTER TABLE stock ADD COLUMN IF NOT EXISTS publiee BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE stock ADD COLUMN IF NOT EXISTS delivrable BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE stock ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE stock ADD COLUMN IF NOT EXISTS prix_maj TIMESTAMP;
ALTER TABLE stock ADD COLUMN IF NOT EXISTS maj_le TIMESTAMP;
-- Les prix sont déjà en XAF entiers (migration 003) ; on date la dernière mise à jour connue.
UPDATE stock SET prix_maj = COALESCE(date_maj, CURRENT_DATE), maj_le = COALESCE(date_maj, CURRENT_DATE);

-- ---------------------------------------------------------------- Stock (STK-02)
-- quantite_disponible = stock PHYSIQUE (nom historique). quantite_bloquee = réservé (colonne et contraintes
-- 0 <= bloqué <= physique créées par la migration 002). Disponible = physique - bloqué.
ALTER TABLE stock ADD CONSTRAINT ck_stock_physique_positif CHECK (quantite_disponible >= 0);

-- Le physique n'est jamais écrit directement : chaque changement est un mouvement daté, signé, motivé.
CREATE TABLE stock_mouvement (
    id             BIGSERIAL PRIMARY KEY,
    stock_id       BIGINT NOT NULL REFERENCES stock (id),
    medicament_id  BIGINT NOT NULL REFERENCES medicament (id),
    pharmacie_id   BIGINT NOT NULL REFERENCES pharmacie (id),
    type           VARCHAR(20) NOT NULL,
    quantite       INTEGER NOT NULL,
    physique_avant INTEGER NOT NULL,
    physique_apres INTEGER NOT NULL CHECK (physique_apres >= 0),
    motif          VARCHAR(255) NOT NULL,
    auteur_id      BIGINT REFERENCES utilisateur (id),
    date_mouvement TIMESTAMP NOT NULL,
    CHECK (physique_apres = physique_avant + quantite)
);
CREATE INDEX idx_stock_mouvement_stock ON stock_mouvement (stock_id, id DESC);

-- Reprise : le stock existant devient un premier mouvement, pour que physique = somme des mouvements.
INSERT INTO stock_mouvement (stock_id, medicament_id, pharmacie_id, type, quantite, physique_avant, physique_apres,
                             motif, auteur_id, date_mouvement)
SELECT id, medicament_id, pharmacie_id, 'REPRISE', quantite_disponible, 0, quantite_disponible,
       'Reprise du stock existant (avant le stock par mouvements)', NULL, CURRENT_TIMESTAMP
FROM stock WHERE quantite_disponible > 0;

-- ---------------------------------------------------------------- Horaires et gardes (PHA-04)
CREATE TABLE pharmacie_horaire (
    id           BIGSERIAL PRIMARY KEY,
    pharmacie_id BIGINT NOT NULL REFERENCES pharmacie (id),
    jour         INTEGER NOT NULL CHECK (jour BETWEEN 1 AND 7),
    ouverture    TIME NOT NULL,
    fermeture    TIME NOT NULL,
    CHECK (fermeture > ouverture)
);
CREATE INDEX idx_pharmacie_horaire ON pharmacie_horaire (pharmacie_id, jour);

CREATE TABLE pharmacie_horaire_exception (
    id           BIGSERIAL PRIMARY KEY,
    pharmacie_id BIGINT NOT NULL REFERENCES pharmacie (id),
    date_jour    DATE NOT NULL,
    fermee       BOOLEAN NOT NULL,
    ouverture    TIME,
    fermeture    TIME,
    libelle      VARCHAR(100),
    CONSTRAINT uk_horaire_exception UNIQUE (pharmacie_id, date_jour),
    CHECK (fermee OR (ouverture IS NOT NULL AND fermeture IS NOT NULL AND fermeture > ouverture))
);

CREATE TABLE garde (
    id              BIGSERIAL PRIMARY KEY,
    pharmacie_id    BIGINT NOT NULL REFERENCES pharmacie (id),
    debut           TIMESTAMP NOT NULL,
    fin             TIMESTAMP NOT NULL,
    statut          VARCHAR(20) NOT NULL,
    motif_rejet     VARCHAR(255),
    demande_par     BIGINT REFERENCES utilisateur (id),
    decide_par      BIGINT REFERENCES utilisateur (id),
    date_demande    TIMESTAMP NOT NULL,
    date_decision   TIMESTAMP,
    CHECK (fin > debut)
);
CREATE INDEX idx_garde_periode ON garde (statut, debut, fin);
CREATE INDEX idx_garde_pharmacie ON garde (pharmacie_id, debut DESC);
