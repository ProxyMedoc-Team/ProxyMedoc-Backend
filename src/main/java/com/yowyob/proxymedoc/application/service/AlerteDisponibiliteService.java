package com.yowyob.proxymedoc.application.service;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.in.AbonneEvenements;
import com.yowyob.proxymedoc.application.port.in.AlertesUseCase;
import com.yowyob.proxymedoc.application.port.out.AlerteDisponibiliteRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;
import com.yowyob.proxymedoc.domain.model.CleProduit;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.AlerteDisponibiliteDeclenchee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockRevenu;
import reactor.core.publisher.Mono;

/**
 * NOT-04 : alertes « de nouveau disponible ». À la réception de {@link StockRevenu} (disponible
 * repassé de 0 à au moins 1 sur une offre publiée), les alertes en attente du même produit dont la
 * zone couvre l'officine se déclenchent : chacune une seule fois (écriture conditionnelle), et sa
 * notification part par l'outbox ({@link AlerteDisponibiliteDeclenchee}), dans la même transaction.
 * Aucune réservation n'est créée.
 */
@Service
public class AlerteDisponibiliteService implements AlertesUseCase, AbonneEvenements {

    private final AlerteDisponibiliteRepositoryPort alertes;
    private final MedicamentRepositoryPort medicaments;
    private final PharmacieRepositoryPort pharmacies;
    private final EvenementsPort evenements;
    private final TransactionalOperator transaction;

    public AlerteDisponibiliteService(AlerteDisponibiliteRepositoryPort alertes, MedicamentRepositoryPort medicaments,
                                      PharmacieRepositoryPort pharmacies, EvenementsPort evenements,
                                      TransactionalOperator transaction) {
        this.alertes = alertes;
        this.medicaments = medicaments;
        this.pharmacies = pharmacies;
        this.evenements = evenements;
        this.transaction = transaction;
    }

    // ------------------------------------------------------------------ Patient

    @Override
    public Mono<List<AlerteDisponibilite>> mesAlertes(Utilisateur patient) {
        return alertes.duPatient(patient.getId()).collectList();
    }

    @Override
    public Mono<AlerteDisponibilite> creer(Utilisateur patient, DemandeAlerte d) {
        LocalDateTime maintenant = LocalDateTime.now();
        return produit(d)
                .map(m -> AlerteDisponibilite.creer(patient.getId(), m.getDenomination(), m.getDosage(),
                        m.getFormeGalenique(), d.lat(), d.lon(), d.rayonKm(), maintenant))
                .flatMap(a -> alertes.clorerExpirees(patient.getId(), a.cle(), maintenant)
                        .then(alertes.existeEnAttente(patient.getId(), a.cle(), maintenant))
                        .flatMap(doublon -> doublon
                                ? Mono.error(new TransitionInterditeException(
                                        "Vous suivez déjà ce produit : supprimez l'alerte existante pour changer de zone"))
                                : alertes.nombreActives(patient.getId(), maintenant))
                        .flatMap(n -> n >= AlerteDisponibilite.MAX_ACTIVES
                                ? Mono.<AlerteDisponibilite>error(new TransitionInterditeException(
                                        "Au plus " + AlerteDisponibilite.MAX_ACTIVES + " alertes actives"))
                                : alertes.save(a)));
    }

    @Override
    public Mono<Void> supprimer(Utilisateur patient, Long id) {
        return alertes.supprimer(id, patient.getId(), LocalDateTime.now())
                .flatMap(ok -> ok ? Mono.<Void>empty() : Mono.error(new IntrouvableException("Alerte introuvable")));
    }

    /** Fiche existante (nom, dosage, forme repris), ou saisie libre. */
    private Mono<Medicament> produit(DemandeAlerte d) {
        if (d.medicamentId() != null) {
            return medicaments.findById(d.medicamentId())
                    .switchIfEmpty(Mono.error(new IntrouvableException("Médicament introuvable")));
        }
        return Mono.fromCallable(() -> {
            Medicament m = new Medicament();
            m.setDenomination(d.denomination());
            m.setDosage(d.dosage());
            m.setFormeGalenique(d.forme());
            return m;
        });
    }

    // ------------------------------------------------------------------ Déclenchement

    @Override
    public Mono<Void> recevoir(EvenementSortant evenement) {
        if (!(evenement.evenement() instanceof StockRevenu revenu)) {
            return Mono.empty();
        }
        return Mono.zip(medicaments.findById(revenu.medicamentId()),
                        pharmacies.findById(revenu.pharmacieId()).filter(Pharmacie::estValidee))
                .flatMap(t -> declencher(CleProduit.de(t.getT1()), t.getT2()));
    }

    private Mono<Void> declencher(CleProduit produit, Pharmacie pharmacie) {
        LocalDateTime maintenant = LocalDateTime.now();
        return alertes.enAttentePour(produit, maintenant)
                .filter(a -> a.couvre(pharmacie.getLatitude(), pharmacie.getLongitude()))
                // Une transaction par alerte : déclenchement et événement de notification ensemble.
                .concatMap(a -> alertes.declencher(a.getId(), pharmacie.getId(), maintenant)
                        .flatMap(gagne -> gagne
                                ? evenements.publier(new AlerteDisponibiliteDeclenchee(a.getId(), a.getPatientId(),
                                        pharmacie.getId()))
                                : Mono.<Void>empty())
                        .as(transaction::transactional))
                .then();
    }
}
