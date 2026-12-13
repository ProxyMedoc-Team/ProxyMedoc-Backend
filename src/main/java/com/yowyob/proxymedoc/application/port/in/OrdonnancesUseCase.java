package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.StatutOrdonnance;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface OrdonnancesUseCase {

    record OrdonnanceDetaillee(Ordonnance ordonnance, String patientNom, String pharmacieNom) {
    }

    /** Patient : PDF, JPG, PNG ou WEBP vers une pharmacie validée. */
    Mono<OrdonnanceDetaillee> envoyer(Utilisateur patient, Long pharmacieId, FichierEnvoye fichier);

    Flux<OrdonnanceDetaillee> lister(Utilisateur user);

    Mono<OrdonnanceDetaillee> obtenir(Long id, Utilisateur user);

    /** Uniquement le patient et la pharmacie destinataire. */
    Mono<FichierStocke> fichier(Long id, Utilisateur user);

    Mono<OrdonnanceDetaillee> changerStatut(Long id, Utilisateur user, StatutOrdonnance statut, String commentaire);
}
