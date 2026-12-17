package com.yowyob.proxymedoc.domain.model;

/**
 * Produit du référentiel médicament (REF-01), tel que le bloc Ordonnances le lit. Sa source est
 * fournie par le bloc Catalogue via {@code ReferentielPort}.
 */
public record ProduitReference(Long id, String denomination, String forme, String dosage, boolean exigeOrdonnance) {
}
