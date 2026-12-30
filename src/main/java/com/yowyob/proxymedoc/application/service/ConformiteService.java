package com.yowyob.proxymedoc.application.service;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.AlertesUseCase;
import com.yowyob.proxymedoc.application.port.in.ConformiteUseCase;
import com.yowyob.proxymedoc.application.port.in.MessagesReservationUseCase;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.PrescriptionDetaillee;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase.ReservationDetaillee;
import com.yowyob.proxymedoc.application.port.out.AnonymisationPort;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import com.yowyob.proxymedoc.application.port.out.DemandeEffacementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.RecusPort;
import com.yowyob.proxymedoc.application.port.out.SignalementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.DemandeEffacement;
import com.yowyob.proxymedoc.domain.model.MessageReservation;
import com.yowyob.proxymedoc.domain.model.NotificationRecue;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.EffacementDemande;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.EffacementRefuse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * CNF-01 / CNF-02. L'export relit les données par les cas d'usage des autres blocs, avec le patient
 * comme acteur : il ne voit que ce que ces blocs lui montrent déjà (pas de brouillon de médecin,
 * pas le fichier d'une ordonnance papier). L'effacement accepté anonymise le compte et efface ce
 * qui n'a pas à être gardé, dans une seule transaction.
 */
@Service
public class ConformiteService implements ConformiteUseCase {

    /** Bornes de l'export : au-delà, on s'arrête (un patient réel en est très loin). */
    private static final int TAILLE_PAGE = Pagination.TAILLE_MAX;
    private static final int PAGES_MAX = 50;

    private final UtilisateurRepositoryPort utilisateurs;
    private final DemandeEffacementRepositoryPort demandes;
    private final SignalementRepositoryPort signalements;
    private final AnonymisationPort anonymisation;
    private final RecusPort recus;
    private final EvenementsPort evenements;
    private final PrescriptionsUseCase prescriptions;
    private final OrdonnancesUseCase ordonnancesPapier;
    private final ReservationsUseCase reservations;
    private final MessagesReservationUseCase messages;
    private final AlertesUseCase alertes;
    private final NotificationsUseCase notifications;
    private final AuditMetier audit;

    public ConformiteService(UtilisateurRepositoryPort utilisateurs, DemandeEffacementRepositoryPort demandes,
                             SignalementRepositoryPort signalements, AnonymisationPort anonymisation, RecusPort recus,
                             EvenementsPort evenements, PrescriptionsUseCase prescriptions,
                             OrdonnancesUseCase ordonnancesPapier, ReservationsUseCase reservations,
                             MessagesReservationUseCase messages, AlertesUseCase alertes,
                             NotificationsUseCase notifications, AuditMetier audit) {
        this.audit = audit;
        this.utilisateurs = utilisateurs;
        this.demandes = demandes;
        this.signalements = signalements;
        this.anonymisation = anonymisation;
        this.recus = recus;
        this.evenements = evenements;
        this.prescriptions = prescriptions;
        this.ordonnancesPapier = ordonnancesPapier;
        this.reservations = reservations;
        this.messages = messages;
        this.alertes = alertes;
        this.notifications = notifications;
    }

    @Override
    public Mono<ExportPatient> exporter(Lecteur lecteur) {
        return ControleAcces.exigerRole(lecteur.utilisateur(), "exporter ses données", Role.PATIENT)
                .flatMap(p -> Mono.zip(
                                toutesLesOrdonnances(p),
                                ordonnancesPapier.lister(p).collectList(),
                                reservations.lister(p).collectList(),
                                alertes.mesAlertes(p),
                                signalements.duPatient(p.getId()).collectList(),
                                demandes.duPatient(p.getId()).collectList(),
                                toutesLesNotifications(lecteur),
                                recus.duPatient(p.getId()).collectList())
                        .flatMap(t -> messagesDe(p, t.getT3()).map(msgs -> new ExportPatient(p, t.getT1(), t.getT2(),
                                t.getT3(), msgs, t.getT4(), t.getT5(), t.getT6(), t.getT7(), t.getT8()))));
    }

    private Mono<List<PrescriptionDetaillee>> toutesLesOrdonnances(Utilisateur patient) {
        return Flux.range(0, PAGES_MAX)
                .concatMap(n -> prescriptions.lister(patient, null, null, Pagination.de(n, TAILLE_PAGE)))
                .takeUntil(page -> (long) (page.page() + 1) * page.taille() >= page.total())
                .concatMapIterable(Page::contenu)
                .collectList();
    }

    private Mono<List<NotificationRecue>> toutesLesNotifications(Lecteur lecteur) {
        return Flux.range(0, PAGES_MAX)
                .concatMap(n -> notifications.mesNotifications(lecteur, false, new Pagination(n, TAILLE_PAGE)))
                .takeUntil(page -> (long) (page.page() + 1) * page.taille() >= page.total())
                .concatMapIterable(Page::contenu)
                .collectList();
    }

    private Mono<Map<Long, List<MessageReservation>>> messagesDe(Utilisateur patient, List<ReservationDetaillee> liste) {
        return Flux.fromIterable(liste)
                .map(d -> d.reservation().getId())
                .concatMap(id -> messages.lire(patient, id).map(c -> Map.entry(id, c.messages())))
                .filter(e -> !e.getValue().isEmpty())
                .collectMap(Map.Entry::getKey, Map.Entry::getValue, LinkedHashMap::new);
    }

    @Override
    @Transactional
    public Mono<DemandeEffacement> demanderEffacement(Utilisateur patient, String motif) {
        return ControleAcces.exigerRole(patient, "demander l'effacement de ses données", Role.PATIENT)
                .flatMap(p -> demandes.duPatient(p.getId()).any(DemandeEffacement::estEnAttente)
                        .flatMap(dejaUne -> dejaUne
                                ? Mono.error(new TransitionInterditeException(
                                        "Une demande d'effacement est déjà en attente de décision"))
                                : demandes.save(DemandeEffacement.demander(p, motif, LocalDateTime.now()))))
                .flatMap(saved -> evenements.publier(new EffacementDemande(saved.getId())).thenReturn(saved));
    }

    @Override
    public Mono<List<DemandeEffacement>> mesEffacements(Utilisateur patient) {
        return ControleAcces.exigerRole(patient, "suivre ses demandes d'effacement", Role.PATIENT)
                .flatMap(p -> demandes.duPatient(p.getId()).collectList());
    }

    @Override
    public Mono<Page<DemandeEffacement>> effacements(Utilisateur admin, String statut, Pagination pagination) {
        return ControleAcces.exigerAdmin(admin, "lister les demandes d'effacement")
                .flatMap(a -> demandes.page(statut(statut), pagination));
    }

    @Override
    @Transactional
    public Mono<DemandeEffacement> decider(Utilisateur admin, Long id, String decision, String motif) {
        return ControleAcces.exigerAdmin(admin, "décider d'une demande d'effacement")
                .flatMap(a -> {
                    boolean accepter = accepter(decision);
                    return demandes.findById(id)
                            .switchIfEmpty(Mono.error(new IntrouvableException("Demande d'effacement introuvable")))
                            .flatMap(d -> {
                                LocalDateTime maintenant = LocalDateTime.now();
                                String avant = d.getStatut().name();
                                d.decider(a, accepter, motif, maintenant);
                                return demandes.save(d)
                                        .flatMap(saved -> audit.enregistrer(a, "DEMANDE_EFFACEMENT", saved.getId(),
                                                        "EFFACEMENT_DECIDE", avant, saved.getStatut().name())
                                                .thenReturn(saved))
                                        .flatMap(saved -> accepter
                                        ? anonymiser(saved.getPatientId(), maintenant).thenReturn(saved)
                                        : evenements.publier(new EffacementRefuse(saved.getId(), saved.getPatientId()))
                                                .thenReturn(saved));
                            });
                });
    }

    /** Le compte (relu brut, hors contexte) puis les données des autres blocs. */
    private Mono<Void> anonymiser(Long patientId, LocalDateTime maintenant) {
        return utilisateurs.findById(patientId)
                .switchIfEmpty(Mono.error(new IntrouvableException("Patient introuvable")))
                .flatMap(u -> {
                    u.anonymiser(maintenant);
                    return utilisateurs.save(u);
                })
                .then(Mono.defer(() -> anonymisation.effacerDonneesPatient(patientId, maintenant)));
    }

    static boolean accepter(String decision) {
        if (decision == null) {
            throw new IllegalArgumentException("La décision est obligatoire (ACCEPTER ou REFUSER)");
        }
        return switch (decision.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "ACCEPTER" -> true;
            case "REFUSER" -> false;
            default -> throw new IllegalArgumentException("Décision inconnue : " + decision + " (ACCEPTER ou REFUSER)");
        };
    }

    private static DemandeEffacement.Statut statut(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return DemandeEffacement.Statut.valueOf(valeur.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Statut inconnu : " + valeur + " (EN_ATTENTE, ACCEPTEE ou REFUSEE)");
        }
    }
}
