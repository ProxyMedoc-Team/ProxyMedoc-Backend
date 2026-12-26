package com.yowyob.proxymedoc.application.port.out;

import java.util.Collection;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface StockRepositoryPort {

    /** Résultat d'un mouvement appliqué : physique avant/après, bloqué et seuil au moment du mouvement. */
    record EtatMouvement(int physiqueAvant, int physiqueApres, int bloque, int seuil) {

        public int disponibleAvant() {
            return Math.max(0, physiqueAvant - bloque);
        }

        public int disponibleApres() {
            return Math.max(0, physiqueApres - bloque);
        }
    }

    Mono<Stock> findById(Long id);

    Mono<Stock> findByMedicamentIdAndPharmacieId(Long medicamentId, Long pharmacieId);

    Flux<Stock> findByPharmacieId(Long pharmacieId);

    /** Offres réservables : actives, publiées, délivrables et avec du disponible. */
    Flux<Stock> findReservables();

    /**
     * REC-03 : offres réservables des seules officines validées, limitées aux dénominations
     * demandées, déjà normalisées comme {@link com.yowyob.proxymedoc.domain.model.CleProduit}. Filtre
     * en base : seules les offres des médicaments de l'ordonnance sont lues.
     */
    Flux<Stock> findReservablesValideesParDenominations(Collection<String> denominations);

    /**
     * Enregistre l'offre (prix, visibilité, seuil…). Les quantités ne sont JAMAIS écrites ici : elles
     * ne changent que par {@link #appliquerMouvement} (bloc 2) ou par le blocage des réservations (bloc 4).
     */
    Mono<Stock> save(Stock stock);

    /**
     * STK-02 : change le physique sous verrou, en une seule écriture conditionnelle. {@code cible}
     * (inventaire) remplace le physique ; sinon {@code delta} s'y ajoute. Vide si le résultat serait
     * inférieur au stock bloqué (ou négatif) : rien n'est modifié.
     */
    Mono<EtatMouvement> appliquerMouvement(Long stockId, Integer delta, Integer cible);

    /**
     * Réserve atomiquement {@code quantite} unités pour une réservation. Retourne {@code false}
     * si le disponible est insuffisant (stock absent, épuisé ou déjà réservé entre-temps).
     */
    Mono<Boolean> bloquer(Long medicamentId, Long pharmacieId, int quantite);

    /** Libère atomiquement {@code quantite} unités précédemment bloquées (refus, annulation, expiration). */
    Mono<Void> liberer(Long medicamentId, Long pharmacieId, int quantite);

    /**
     * Retrait au comptoir : sort atomiquement {@code quantite} unités bloquées du stock physique
     * (stock et bloqué diminuent ensemble). Retourne {@code false} si le stock ne les contient plus.
     */
    Mono<Boolean> consommer(Long medicamentId, Long pharmacieId, int quantite);
}
