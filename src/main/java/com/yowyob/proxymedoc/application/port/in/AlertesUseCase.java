package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** NOT-04 : alertes « de nouveau disponible » du patient connecté. */
public interface AlertesUseCase {

    /**
     * Produit désigné soit par une fiche existante ({@code medicamentId}, ex. depuis un résultat de
     * recherche), soit par son nom, son dosage et sa forme.
     */
    record DemandeAlerte(Long medicamentId, String denomination, String dosage, String forme,
                         Double lat, Double lon, Double rayonKm) {
    }

    Mono<List<AlerteDisponibilite>> mesAlertes(Utilisateur patient);

    /** 409 si une alerte en attente existe déjà pour ce produit, ou au-delà de 20 alertes actives. */
    Mono<AlerteDisponibilite> creer(Utilisateur patient, DemandeAlerte demande);

    /** 404 si elle n'existe pas ou n'est pas à ce patient. */
    Mono<Void> supprimer(Utilisateur patient, Long id);
}
