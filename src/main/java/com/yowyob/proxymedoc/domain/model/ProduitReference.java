package com.yowyob.proxymedoc.domain.model;

/**
 * Médicament prescriptible, tel que le bloc Ordonnances le lit via {@code ReferentielPort} : une
 * entrée du catalogue d'une officine validée, dont l'offre est active.
 */
public record ProduitReference(Long id, String denomination, String forme, String dosage, boolean exigeOrdonnance) {
}
