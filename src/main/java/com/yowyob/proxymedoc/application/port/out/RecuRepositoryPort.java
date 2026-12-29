package com.yowyob.proxymedoc.application.port.out;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.Reglement;
import reactor.core.publisher.Mono;

/** REG-02 : enregistrement d'un reçu, dans la transaction de la délivrance. */
public interface RecuRepositoryPort {

    record Ligne(String produit, String uniteVente, int quantite, int prixUnitaire) {
    }

    record Nouveau(Long reservationId, Long pharmacieId, String pharmacieNom, Long patientId,
                   String codeOrdonnance, Reglement reglement, List<Ligne> lignes) {
    }

    /** Renvoie le numéro du reçu. */
    Mono<String> emettre(Nouveau recu);
}
