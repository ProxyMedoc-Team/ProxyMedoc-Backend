package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import java.util.UUID;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.OffreDetaillee;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * REC-03 : officines qui couvrent une ordonnance du patient. Une ligne est couverte par une officine
 * validée si son catalogue a une offre réservable du même produit
 * ({@link com.yowyob.proxymedoc.domain.model.CleProduit}) avec assez de disponible pour le reliquat.
 * Résultat indicatif : le stock peut changer avant la réservation.
 */
public interface CouvertureOrdonnanceUseCase {

    /** Une ligne et l'offre qui la couvre ({@code null} si l'officine ne la couvre pas). */
    record LigneCouverte(LignePrescription ligne, OffreDetaillee offre) {
        public boolean couverte() {
            return offre != null;
        }
    }

    /**
     * Couverture par une officine. {@code distanceKm} à vol d'oiseau, {@code null} sans position ;
     * {@code prixTotal} en FCFA pour les lignes couvertes (prix × reliquat).
     */
    record Couverture(Pharmacie pharmacie, List<LigneCouverte> lignes, Double distanceKm, long prixTotal) {
        public long couvertes() {
            return lignes.stream().filter(LigneCouverte::couverte).count();
        }

        public boolean complete() {
            return couvertes() == lignes.size();
        }
    }

    /**
     * Officines qui couvrent toutes les lignes restant à délivrer (ou au moins une si
     * {@code partielles}), les complètes d'abord, puis par nombre de lignes couvertes, distance,
     * prix total. 403 si l'utilisateur n'est pas le patient ; 404 si l'ordonnance ne lui est pas
     * visible ; 409 si elle n'est plus active.
     */
    Mono<List<Couverture>> couverture(UUID prescriptionId, Utilisateur patient, Double lat, Double lon, boolean partielles);
}
