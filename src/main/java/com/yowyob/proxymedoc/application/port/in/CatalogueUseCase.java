package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Catalogue par pharmacie : chaque médicament appartient à une pharmacie, qui seule le crée, le
 * modifie, fixe son prix et gère son stock. L'admin peut corriger une fiche (modération).
 */
public interface CatalogueUseCase {

    record FicheMedicament(Medicament medicament, String pharmacieNom) {
    }

    /** Suggestion pendant la saisie du patient (une seule entrée par dénomination/dosage/forme). */
    record Suggestion(Long id, String denomination, String categorie, String dosage, String formeGalenique) {
    }

    /** Tous les médicaments, ou le catalogue d'une pharmacie. */
    Flux<FicheMedicament> catalogue(Long pharmacieId);

    Mono<FicheMedicament> fiche(Long id);

    Mono<FicheMedicament> creer(Utilisateur pharmacien, Medicament fiche, Integer quantite, Integer prixUnitaire,
                                FichierEnvoye photo, FichierEnvoye notice);

    Mono<FicheMedicament> modifier(Utilisateur user, Long id, Medicament donnees);

    Mono<Stock> majStock(Utilisateur pharmacien, Long medicamentId, Integer quantite, Integer prixUnitaire, Integer seuilAlerte);

    /** STK-05 : désactive l'offre (jamais de suppression : réservations, reçus et mouvements restent). */
    Mono<Void> retirer(Utilisateur pharmacien, Long medicamentId);

    Mono<List<Suggestion>> suggestions(String requete);
}
