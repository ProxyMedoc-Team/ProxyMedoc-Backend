package com.yowyob.proxymedoc.application.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.in.SignalementsUseCase;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.SignalementRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Signalement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.SignalementRecu;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.SignalementTraite;
import reactor.core.publisher.Mono;

/** SIG-01. L'identité du patient ne sort jamais vers l'officine (ni le payload, ni la notification). */
@Service
public class SignalementService implements SignalementsUseCase {

    private static final String LIBELLE = "Signalement";

    private final SignalementRepositoryPort signalements;
    private final PharmacieRepositoryPort pharmacies;
    private final MedicamentRepositoryPort medicaments;
    private final EvenementsPort evenements;
    private final AuditMetier audit;

    public SignalementService(SignalementRepositoryPort signalements, PharmacieRepositoryPort pharmacies,
                              MedicamentRepositoryPort medicaments, EvenementsPort evenements, AuditMetier audit) {
        this.audit = audit;
        this.signalements = signalements;
        this.pharmacies = pharmacies;
        this.medicaments = medicaments;
        this.evenements = evenements;
    }

    @Override
    @Transactional
    public Mono<Signalement> signaler(Utilisateur patient, DemandeSignalement d) {
        return ControleAcces.exigerRole(patient, "signaler une erreur", Role.PATIENT)
                .flatMap(p -> {
                    Signalement s = Signalement.signaler(p, d.pharmacieId(), Signalement.type(d.type()), d.offreId(),
                            d.message(), LocalDateTime.now());
                    return officineValidee(s.getPharmacieId())
                            .then(offreDeLOfficine(s.getOffreId(), s.getPharmacieId()))
                            .then(Mono.defer(() -> signalements.save(s)));
                })
                .flatMap(saved -> evenements.publier(new SignalementRecu(saved.getId(), saved.getPharmacieId()))
                        .thenReturn(saved));
    }

    @Override
    public Mono<List<Signalement>> mesSignalements(Utilisateur patient) {
        return ControleAcces.exigerRole(patient, "suivre ses signalements", Role.PATIENT)
                .flatMap(p -> signalements.duPatient(p.getId()).collectList());
    }

    @Override
    public Mono<Page<Signalement>> deMonOfficine(Utilisateur membre, String statut, Pagination pagination) {
        return ControleAcces.exigerOfficine(membre, "lire les signalements")
                .flatMap(pharmacieId -> signalements.deLOfficine(pharmacieId, statut(statut), pagination));
    }

    @Override
    @Transactional
    public Mono<Signalement> traiter(Utilisateur membre, Long id, String reponse) {
        return ControleAcces.exigerOfficine(membre, "traiter un signalement")
                .flatMap(pharmacieId -> ControleAcces.exigerAcces(signalements.findById(id), membre,
                        (u, s) -> Objects.equals(s.getPharmacieId(), pharmacieId), "traiter un signalement", LIBELLE))
                .flatMap(s -> {
                    s.traiter(membre, reponse, LocalDateTime.now());
                    return signalements.traiter(s).flatMap(ok -> ok
                            ? Mono.just(s)
                            : Mono.error(new TransitionInterditeException("Ce signalement est déjà traité")));
                })
                .flatMap(s -> audit.enregistrer(membre, "OFFICINE", s.getPharmacieId(), "SIGNALEMENT", s.getId(),
                                "SIGNALEMENT_TRAITE", Signalement.Statut.OUVERT.name(), s.getStatut().name())
                        .then(evenements.publier(new SignalementTraite(s.getId(), s.getPatientId())))
                        .thenReturn(s));
    }

    private Mono<Pharmacie> officineValidee(Long pharmacieId) {
        return pharmacies.findById(pharmacieId)
                .filter(Pharmacie::estValidee)
                .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable")));
    }

    /** L'offre visée doit appartenir au catalogue de cette officine (sinon 404, sans en dire plus). */
    private Mono<Void> offreDeLOfficine(Long offreId, Long pharmacieId) {
        if (offreId == null) {
            return Mono.empty();
        }
        return medicaments.findById(offreId)
                .filter(m -> Objects.equals(m.getPharmacieId(), pharmacieId))
                .switchIfEmpty(Mono.error(new IntrouvableException("Offre introuvable dans cette pharmacie")))
                .then();
    }

    private static Signalement.Statut statut(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return Signalement.Statut.valueOf(valeur.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Statut inconnu : " + valeur + " (OUVERT ou TRAITE)");
        }
    }
}
