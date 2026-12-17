package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.ProduitReference;
import reactor.core.publisher.Mono;

/**
 * Référentiel médicament (REF-01), fourni par le bloc Catalogue. Le bloc Ordonnances ne lit les
 * produits que par ce port : quand le référentiel commun existera, seul l'adaptateur changera.
 */
public interface ReferentielPort {

    /** Le produit, ou vide s'il n'existe pas. */
    Mono<ProduitReference> trouver(Long id);
}
