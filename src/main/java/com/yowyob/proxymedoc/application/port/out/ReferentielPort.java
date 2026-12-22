package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.ProduitReference;
import reactor.core.publisher.Mono;

/**
 * Médicaments prescriptibles, fournis par le bloc Catalogue. Le référentiel commun (REF-01) a été
 * abandonné : chaque officine a son propre catalogue, et seuls les médicaments à l'offre active
 * d'une officine validée sont retenus. Le bloc Ordonnances ne lit les produits que par ce port.
 */
public interface ReferentielPort {

    /** Le produit, ou vide s'il n'existe pas, si son offre est désactivée ou si son officine n'est pas validée. */
    Mono<ProduitReference> trouver(Long id);
}
