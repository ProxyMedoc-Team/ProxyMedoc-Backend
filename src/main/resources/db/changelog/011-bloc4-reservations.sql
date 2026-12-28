--liquibase formatted sql

--changeset proxymedoc:bloc4-lignes-historique
--comment: RES-01 / RES-07 : lignes d'une réservation et historique des étapes.
CREATE TABLE reservation_ligne (
    id                    BIGSERIAL PRIMARY KEY,
    reservation_id        BIGINT NOT NULL REFERENCES reservation (id),
    medicament_id         BIGINT NOT NULL REFERENCES medicament (id),
    ligne_prescription_id BIGINT REFERENCES ligne_prescription (id),
    quantite              INTEGER NOT NULL,
    quantite_delivree     INTEGER NOT NULL DEFAULT 0,
    prix_unitaire         INTEGER,
    CONSTRAINT uk_reservation_ligne UNIQUE (reservation_id, medicament_id),
    CONSTRAINT ck_reservation_ligne_quantites
        CHECK (quantite > 0 AND quantite_delivree >= 0 AND quantite_delivree <= quantite)
);

CREATE TABLE reservation_historique (
    id             BIGSERIAL PRIMARY KEY,
    reservation_id BIGINT NOT NULL REFERENCES reservation (id),
    ancien_statut  VARCHAR(30),
    nouveau_statut VARCHAR(30) NOT NULL,
    auteur_id      BIGINT REFERENCES utilisateur (id),
    motif          VARCHAR(255),
    cree_le        TIMESTAMP NOT NULL DEFAULT now()
);
CREATE INDEX idx_reservation_historique ON reservation_historique (reservation_id, id);
