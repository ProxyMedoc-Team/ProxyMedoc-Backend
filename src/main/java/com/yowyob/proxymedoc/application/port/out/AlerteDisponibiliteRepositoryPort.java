package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;
import com.yowyob.proxymedoc.domain.model.CleProduit;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Alertes « de nouveau disponible » (NOT-04). */
public interface AlerteDisponibiliteRepositoryPort {

    /** Enregistre une nouvelle alerte ; erreur de doublon si une alerte en attente existe déjà pour ce produit. */
    Mono<AlerteDisponibilite> save(AlerteDisponibilite alerte);

    Mono<AlerteDisponibilite> findById(Long id);

    /** Alertes non supprimées du patient, les plus récentes d'abord. */
    Flux<AlerteDisponibilite> duPatient(Long patientId);

    /** Alertes en attente et non expirées du patient. */
    Mono<Long> nombreActives(Long patientId, LocalDateTime maintenant);

    /** Une alerte en attente et non expirée du patient pour ce produit (doublon) ? */
    Mono<Boolean> existeEnAttente(Long patientId, CleProduit produit, LocalDateTime maintenant);

    /**
     * Clôt (comme supprimées) les alertes expirées sans déclenchement du patient pour ce produit :
     * elles ne bloquent plus la création d'une nouvelle alerte (index unique).
     */
    Mono<Void> clorerExpirees(Long patientId, CleProduit produit, LocalDateTime maintenant);

    /** Alertes en attente et non expirées pour ce produit, toutes zones confondues. */
    Flux<AlerteDisponibilite> enAttentePour(CleProduit produit, LocalDateTime maintenant);

    /**
     * Déclenche l'alerte si elle est encore en attente (écriture conditionnelle) : {@code true} pour
     * un seul appelant, même si deux remontées de stock arrivent en même temps.
     */
    Mono<Boolean> declencher(Long id, Long pharmacieId, LocalDateTime maintenant);

    /** Suppression par le patient ; {@code false} si elle n'existe pas ou n'est pas à lui. */
    Mono<Boolean> supprimer(Long id, Long patientId, LocalDateTime maintenant);
}
