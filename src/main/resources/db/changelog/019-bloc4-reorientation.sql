--liquibase formatted sql

--changeset proxymedoc:bloc4-reorientation
--comment: RES-06 : une réservation refusée, annulée ou expirée n'est réorientée qu'une fois.
ALTER TABLE reservation ADD COLUMN IF NOT EXISTS reorientee_vers BIGINT REFERENCES reservation (id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_reservation_reorientee_vers ON reservation (reorientee_vers);
