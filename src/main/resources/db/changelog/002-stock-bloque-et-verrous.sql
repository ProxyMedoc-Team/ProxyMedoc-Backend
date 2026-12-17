--liquibase formatted sql

--changeset proxymedoc:003-stock-bloque
--comment: Réservations : quantité bloquée sur le stock et verrous optimistes sur les agrégats modifiés concurremment.

ALTER TABLE stock ADD COLUMN quantite_bloquee INTEGER NOT NULL DEFAULT 0;
ALTER TABLE stock ADD CONSTRAINT ck_stock_bloque_positif CHECK (quantite_bloquee >= 0);
ALTER TABLE stock ADD CONSTRAINT ck_stock_bloque_disponible CHECK (quantite_bloquee <= quantite_disponible);

ALTER TABLE stock ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE reservation ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE ordonnance ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE pharmacie ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
