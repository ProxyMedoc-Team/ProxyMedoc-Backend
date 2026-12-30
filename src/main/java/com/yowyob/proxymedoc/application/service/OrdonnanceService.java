package com.yowyob.proxymedoc.application.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PrescriptionRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.ResultatVerification;
import com.yowyob.proxymedoc.domain.service.Empreinte;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutOrdonnance;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnancePapierChangee;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Le fichier est stocké dans uploads/ordonnances/, qui n'est jamais servi publiquement. */
@Service
public class OrdonnanceService implements OrdonnancesUseCase {

    private final OrdonnanceRepositoryPort ordonnances;
    private final PharmacieRepositoryPort pharmacies;
    private final UtilisateurRepositoryPort utilisateurs;
    private final StockageFichiersPort fichiers;
    private final EvenementsPort evenements;
    private final PrescriptionRepositoryPort transcriptions;
    private final TransactionalOperator transaction;
    private final AuditMetier audit;

    public OrdonnanceService(OrdonnanceRepositoryPort ordonnances, PharmacieRepositoryPort pharmacies,
                             UtilisateurRepositoryPort utilisateurs, StockageFichiersPort fichiers,
                             EvenementsPort evenements, PrescriptionRepositoryPort transcriptions,
                             TransactionalOperator transaction, AuditMetier audit) {
        this.ordonnances = ordonnances;
        this.pharmacies = pharmacies;
        this.utilisateurs = utilisateurs;
        this.fichiers = fichiers;
        this.evenements = evenements;
        this.transcriptions = transcriptions;
        this.transaction = transaction;
        this.audit = audit;
    }

    @Override
    // Pas de transaction autour de l'écriture du fichier : une seule sauvegarde en base suit,
    // et on évite de garder une connexion R2DBC pendant l'I/O disque.
    public Mono<OrdonnanceDetaillee> envoyer(Utilisateur patient, Long pharmacieId, FichierEnvoye fichier) {
        if (patient == null || !patient.estPatient()) {
            return Mono.error(new AccesRefuseException("Réservé aux patients"));
        }
        if (fichier == null || fichier.estVide()) {
            return Mono.error(new IllegalArgumentException("Le fichier de l'ordonnance est requis (PDF ou photo)"));
        }
        return pharmacies.findById(pharmacieId)
                .filter(Pharmacie::estValidee)
                .switchIfEmpty(Mono.error(new IllegalArgumentException("Pharmacie introuvable")))
                .flatMap(pharmacie -> {
                    // Empreinte du fichier tel qu'envoyé : une même image déjà déposée est signalée
                    // au pharmacien (suspicion de réutilisation), sans bloquer le patient.
                    String empreinte = Empreinte.sha256(fichier.contenu());
                    return ordonnances.existsByEmpreinte(empreinte)
                            .flatMap(doublon -> fichiers.stocker(fichier, "ordonnances", "fichiers", TypeFichier.ORDONNANCE)
                                    .flatMap(url -> Mono.defer(() -> ordonnances.save(Ordonnance.envoyer(
                                                    patient.getId(), pharmacieId, url, empreinte, doublon)))
                                            .flatMap(saved -> audit.enregistrer(patient, "OFFICINE", pharmacieId,
                                                            "ORDONNANCE_PAPIER", saved.getId(),
                                                            "ORDONNANCE_PAPIER_DEPOSEE", null, saved.getStatut().name())
                                                    .then(evenements.publier(changement(saved)))
                                                    .thenReturn(new OrdonnanceDetaillee(saved, patient.nomAffiche(),
                                                            pharmacie.getNom(), null)))
                                            .as(transaction::transactional)));
                });
    }

    /** Patient : les siennes. Pharmacien : celles reçues. L'admin n'y a pas accès (donnée médicale). */
    @Override
    public Flux<OrdonnanceDetaillee> lister(Utilisateur user) {
        Flux<Ordonnance> liste;
        if (user != null && user.getRole() == Role.PHARMACIE && user.getPharmacieId() != null) {
            // Préparateur : aucune ordonnance (IDN-06).
            liste = user.estTitulaire() ? ordonnances.findByPharmacieId(user.getPharmacieId()) : Flux.empty();
        } else if (user != null && user.estPatient()) {
            liste = ordonnances.findByPatientId(user.getId());
        } else {
            liste = Flux.empty();
        }
        return liste.collectList().flatMapMany(this::detailler);
    }

    @Override
    public Mono<OrdonnanceDetaillee> obtenir(Long id, Utilisateur user) {
        return trouverVisible(id, user).flatMap(o -> detailler(List.of(o)).single());
    }

    @Override
    public Mono<FichierStocke> fichier(Long id, Utilisateur user) {
        return trouverVisible(id, user)
                .flatMap(o -> fichiers.lire(o.getFichierUrl()))
                .switchIfEmpty(Mono.error(new IntrouvableException("Fichier introuvable")));
    }

    @Override
    @Transactional
    public Mono<OrdonnanceDetaillee> changerStatut(Long id, Utilisateur user, StatutOrdonnance statut, String commentaire) {
        return trouverVisible(id, user)
                .flatMap(o -> {
                    StatutOrdonnance ancienStatut = o.getStatut();
                    o.changerStatut(user, statut, commentaire);
                    return ordonnances.save(o)
                            .flatMap(saved -> audit.enregistrer(user, "OFFICINE", saved.getPharmacieId(),
                                            "ORDONNANCE_PAPIER", saved.getId(), "ORDONNANCE_PAPIER_STATUT_MODIFIE",
                                            ancienStatut.name(), saved.getStatut().name())
                                    .thenReturn(saved));
                })
                .flatMap(saved -> evenements.publier(changement(saved)).thenReturn(saved))
                .flatMap(saved -> detailler(List.of(saved)).single());
    }

    @Override
    @Transactional
    public Mono<OrdonnanceDetaillee> verifier(Long id, Utilisateur user, ResultatVerification resultat, String motif) {
        return trouverVisible(id, user)
                .flatMap(o -> transcriptions.findByOrdonnancePapierId(id).hasElement().flatMap(transcrite -> {
                    if (transcrite) {
                        return Mono.error(new TransitionInterditeException(
                                "Cette ordonnance a déjà été transcrite : sa vérification ne peut plus changer"));
                    }
                    ResultatVerification ancienResultat = o.getResultatVerification();
                    o.verifier(user, resultat, motif, LocalDateTime.now());
                    return ordonnances.save(o)
                            .flatMap(saved -> audit.enregistrer(user, "OFFICINE", saved.getPharmacieId(),
                                            "ORDONNANCE_PAPIER", saved.getId(), "ORDONNANCE_PAPIER_VERIFIEE",
                                            ancienResultat == null ? "NON_VERIFIEE" : ancienResultat.name(),
                                            saved.getResultatVerification().name())
                                    .thenReturn(saved));
                }))
                .flatMap(saved -> detailler(List.of(saved)).single());
    }

    /** NOT-01 : le bloc 5 prévient le patient ou l'officine, sans le commentaire de l'officine. */
    private static OrdonnancePapierChangee changement(Ordonnance o) {
        return new OrdonnancePapierChangee(o.getId(), o.getPatientId(), o.getPharmacieId(), o.getStatut());
    }

    private Mono<Ordonnance> trouverVisible(Long id, Utilisateur user) {
        return ControleAcces.exigerAcces(ordonnances.findById(id), user, (u, o) -> o.estVisiblePar(u),
                "consulter une ordonnance", "Ordonnance");
    }

    private Flux<OrdonnanceDetaillee> detailler(List<Ordonnance> liste) {
        if (liste.isEmpty()) {
            return Flux.empty();
        }
        return Mono.zip(
                        pharmacies.findAllById(liste.stream().map(Ordonnance::getPharmacieId).filter(Objects::nonNull).distinct().toList())
                                .collectMap(Pharmacie::getId, Pharmacie::getNom),
                        utilisateurs.findAllById(liste.stream().map(Ordonnance::getPatientId).filter(Objects::nonNull).distinct().toList())
                                .collectMap(Utilisateur::getId, Utilisateur::nomAffiche),
                        transcriptions.findByOrdonnancePapierIds(liste.stream().map(Ordonnance::getId).toList())
                                .collectMap(Prescription::getOrdonnancePapierId, Prescription::getId))
                .flatMapMany(t -> {
                    Map<Long, UUID> transcrites = t.getT3();
                    return Flux.fromIterable(liste).map(o -> new OrdonnanceDetaillee(o,
                            t.getT2().get(o.getPatientId()), t.getT1().get(o.getPharmacieId()), transcrites.get(o.getId())));
                });
    }
}
