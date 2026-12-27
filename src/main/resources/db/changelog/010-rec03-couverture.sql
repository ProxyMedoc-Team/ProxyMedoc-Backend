--liquibase formatted sql

--changeset proxymedoc:rec03-index-couverture
--comment: REC-03 : la couverture d'une ordonnance ne lit plus toutes les offres réservables, seulement celles des médicaments de l'ordonnance.
-- Même expression que StockR2dbcRepository.findReservablesValideesParDenominations : à garder identique.
CREATE INDEX IF NOT EXISTS idx_medicament_denomination_normalisee
    ON medicament (btrim(regexp_replace(translate(lower(denomination), 'àáâãäåèéêëìíîïòóôõöùúûüýÿçñÀÁÂÃÄÅÈÉÊËÌÍÎÏÒÓÔÕÖÙÚÛÜÝŸÇÑ', 'aaaaaaeeeeiiiiooooouuuuyycnaaaaaaeeeeiiiiooooouuuuyycn'), '\s+', ' ', 'g')));
-- Offres réservables (hors condition sur les quantités, qui changent sans cesse).
CREATE INDEX IF NOT EXISTS idx_stock_reservable
    ON stock (medicament_id) WHERE active AND publiee AND delivrable;

--changeset proxymedoc:rec03-unite-vente
--comment: REC-03 : unité de vente de l'offre (boîte, flacon…), comparée à l'unité de la ligne d'ordonnance. Vide = l'offre ne couvre aucune ligne tant que l'officine ne l'a pas renseignée.
ALTER TABLE stock ADD COLUMN IF NOT EXISTS unite_vente VARCHAR(30);
