--liquibase formatted sql

--changeset proxymedoc:bloc4-reprise-anciennes-reservations
INSERT INTO reservation_ligne (reservation_id, medicament_id, quantite, quantite_delivree)
SELECT r.id, r.medicament_id, r.quantite, CASE WHEN r.statut = 'RETIREE' THEN r.quantite ELSE 0 END
FROM reservation r
WHERE r.quantite > 0
  AND NOT EXISTS (SELECT 1 FROM reservation_ligne l WHERE l.reservation_id = r.id);

--changeset proxymedoc:bloc4-unite-et-montants
ALTER TABLE reservation_ligne ADD COLUMN IF NOT EXISTS unite_vente VARCHAR(50);
ALTER TABLE recu_ligne ADD COLUMN IF NOT EXISTS unite_vente VARCHAR(50);
ALTER TABLE recu_ligne ALTER COLUMN prix_unitaire TYPE INTEGER;

--changeset proxymedoc:bloc4-numerotation-recus
CREATE TABLE recu_compteur (
    pharmacie_id  BIGINT NOT NULL REFERENCES pharmacie (id),
    annee         INTEGER NOT NULL,
    dernier       INTEGER NOT NULL,
    PRIMARY KEY (pharmacie_id, annee)
);
