package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.in.HabilitationsUseCase;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.HabilitationPort;
import com.yowyob.proxymedoc.application.port.out.HabilitationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Habilitation;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.HabilitationDecidee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.HabilitationDemandee;
import com.yowyob.proxymedoc.domain.service.CalculOuverture;

/**
 * Bloc 1 — IDN-04 / IDN-05 : habilitations professionnelles. Fournit aussi {@link HabilitationPort}
 * aux blocs 3 (prescription) et 4 (délivrance) : l'habilitation est relue à chaque action.
 */
@Service
public class HabilitationService implements HabilitationsUseCase, HabilitationPort {

    /** Pièces stockées hors de la zone publique (/uploads/habilitations est interdit au public). */
    static final String ZONE = "habilitations";

    private final HabilitationRepositoryPort habilitations;
    private final UtilisateurRepositoryPort utilisateurs;
    private final StockageFichiersPort fichiers;
    private final EvenementsPort evenements;
    private final AuditMetier audit;

    public HabilitationService(HabilitationRepositoryPort habilitations, UtilisateurRepositoryPort utilisateurs,
                               StockageFichiersPort fichiers, EvenementsPort evenements, AuditMetier audit) {
        this.habilitations = habilitations;
        this.utilisateurs = utilisateurs;
        this.fichiers = fichiers;
        this.evenements = evenements;
        this.audit = audit;
    }

    private static LocalDateTime maintenant() {
        return CalculOuverture.maintenant();
    }

    // ------------------------------------------------------------------ HabilitationPort (blocs 3, 4)

    @Override
    public Mono<Boolean> estMedecinHabilite(Utilisateur medecin) {
        return estHabilite(medecin, Role.MEDECIN, TypeHabilitation.MEDECIN);
    }

    @Override
    public Mono<Boolean> estPharmacienHabilite(Utilisateur pharmacien) {
        return estHabilite(pharmacien, Role.PHARMACIE, TypeHabilitation.PHARMACIEN_TITULAIRE);
    }

    private Mono<Boolean> estHabilite(Utilisateur u, Role role, TypeHabilitation type) {
        if (u == null || u.getId() == null || u.getRole() != role) {
            return Mono.just(false);
        }
        LocalDate aujourdHui = maintenant().toLocalDate();
        return habilitations.enCours(u.getId(), type).map(h -> h.estValide(aujourdHui)).defaultIfEmpty(false);
    }

    // ------------------------------------------------------------------ IDN-04 : demande

    @Override
    @Transactional
    public Mono<Habilitation> demander(Utilisateur demandeur, TypeHabilitation type, String numero,
                                       List<FichierEnvoye> pieces) {
        LocalDateTime instant = maintenant();
        List<FichierEnvoye> envoyees = pieces == null ? List.of()
                : pieces.stream().filter(f -> f != null && !f.estVide()).toList();
        Habilitation verifiee;
        try {
            // Contrôles (rôle, type, numéro, nombre de pièces) avant de stocker le moindre fichier.
            verifiee = Habilitation.demander(demandeur, type, numero,
                    Collections.nCopies(envoyees.size(), "-"), instant);
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
        LocalDate aujourdHui = instant.toLocalDate();
        return habilitations.enCours(demandeur.getId(), verifiee.getType())
                .flatMap(existante -> {
                    if (existante.estEnCours(aujourdHui)) {
                        return Mono.<Boolean>error(new TransitionInterditeException(existante.getStatut() == StatutHabilitation.DEMANDEE
                                ? "Une demande d'habilitation est déjà en cours d'examen"
                                : "Vous avez déjà une habilitation " + existante.statutEffectif(aujourdHui).name()));
                    }
                    // Expirée : on l'archive pour laisser place à la nouvelle demande.
                    StatutHabilitation ancienStatut = existante.getStatut();
                    return habilitations.changerStatut(existante.getId(), ancienStatut, StatutHabilitation.EXPIREE,
                                    existante.getMotif(), null, null, instant)
                            .flatMap(ok -> ok
                                    ? audit.enregistrer(demandeur, "HABILITATION", existante.getId(),
                                            "HABILITATION_EXPIREE", ancienStatut.name(), StatutHabilitation.EXPIREE.name())
                                    : Mono.error(new TransitionInterditeException(
                                            "Cette habilitation vient d'être modifiée : réessayez")))
                            .thenReturn(true);
                })
                .then(Flux.fromIterable(envoyees)
                        .concatMap(f -> fichiers.stocker(f, ZONE, "pieces", TypeFichier.DOCUMENT))
                        .collectList())
                .flatMap(references -> habilitations.save(
                        Habilitation.demander(demandeur, type, numero, references, instant)))
                .flatMap(h -> audit.enregistrer(demandeur, "HABILITATION", h.getId(), "HABILITATION_DEMANDEE",
                                null, h.getStatut().name())
                        .then(evenements.publier(new HabilitationDemandee(h.getId(), h.getType(),
                                demandeur.nomAffiche(), h.getNumero())))
                        .thenReturn(h));
    }

    @Override
    public Mono<List<Habilitation>> miennes(Utilisateur utilisateur) {
        return habilitations.parUtilisateur(utilisateur.getId()).collectList();
    }

    // ------------------------------------------------------------------ IDN-05 : décisions

    @Override
    public Mono<Page<HabilitationDetaillee>> parStatut(StatutHabilitation statut, Pagination pagination) {
        return habilitations.parStatut(statut, maintenant().toLocalDate(), pagination)
                .flatMap(page -> detailler(page.contenu()).map(page::avec));
    }

    @Override
    @Transactional
    public Mono<HabilitationDetaillee> valider(Utilisateur admin, Long id, LocalDate dateExpiration) {
        LocalDateTime instant = maintenant();
        return trouver(id)
                .flatMap(h -> {
                    h.verifierValidable(dateExpiration, instant.toLocalDate());
                    return changer(h, StatutHabilitation.VALIDEE, null, dateExpiration, admin, instant);
                })
                .flatMap(h -> notifier(h, false, null));
    }

    @Override
    @Transactional
    public Mono<HabilitationDetaillee> rejeter(Utilisateur admin, Long id, String motif) {
        LocalDateTime instant = maintenant();
        return motif(motif).flatMap(m -> trouver(id)
                .flatMap(h -> {
                    h.verifierRejetable(instant.toLocalDate());
                    return changer(h, StatutHabilitation.REJETEE, m, null, admin, instant);
                })
                .flatMap(h -> notifier(h, false, m)));
    }

    @Override
    @Transactional
    public Mono<HabilitationDetaillee> suspendre(Utilisateur admin, Long id, String motif) {
        LocalDateTime instant = maintenant();
        return motif(motif).flatMap(m -> trouver(id)
                .flatMap(h -> {
                    h.verifierSuspendable(instant.toLocalDate());
                    return changer(h, StatutHabilitation.SUSPENDUE, m, null, admin, instant);
                })
                .flatMap(h -> notifier(h, false, m)));
    }

    @Override
    @Transactional
    public Mono<HabilitationDetaillee> reactiver(Utilisateur admin, Long id) {
        LocalDateTime instant = maintenant();
        return trouver(id)
                .flatMap(h -> {
                    h.verifierReactivable(instant.toLocalDate());
                    return changer(h, StatutHabilitation.VALIDEE, null, null, admin, instant);
                })
                .flatMap(h -> notifier(h, true, null));
    }

    @Override
    public Mono<FichierStocke> piece(Long id, int numero) {
        return trouver(id)
                .flatMap(h -> {
                    List<String> refs = h.references();
                    return numero < 1 || numero > refs.size()
                            ? Mono.<FichierStocke>error(new IntrouvableException("Pièce introuvable"))
                            : fichiers.lire(refs.get(numero - 1));
                })
                .switchIfEmpty(Mono.error(new IntrouvableException("Pièce introuvable")));
    }

    // ------------------------------------------------------------------ outils

    private Mono<Habilitation> trouver(Long id) {
        return habilitations.findById(id).switchIfEmpty(Mono.error(new IntrouvableException("Habilitation introuvable")));
    }

    private static Mono<String> motif(String motif) {
        try {
            return Mono.just(Habilitation.verifierMotif(motif));
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
    }

    /** Une seule décision gagne : le statut n'est changé que s'il n'a pas bougé depuis la lecture. */
    private Mono<Habilitation> changer(Habilitation h, StatutHabilitation nouveau, String motif, LocalDate expiration,
                                       Utilisateur admin, LocalDateTime instant) {
        StatutHabilitation ancien = h.getStatut();
        return habilitations.changerStatut(h.getId(), h.getStatut(), nouveau, motif, expiration,
                        admin == null ? null : admin.getId(), instant)
                .flatMap(ok -> ok ? trouver(h.getId())
                        : Mono.error(new TransitionInterditeException(
                                "Cette habilitation vient d'être traitée par un autre administrateur : rechargez la page")))
                .flatMap(modifiee -> audit.enregistrer(admin, "HABILITATION", modifiee.getId(),
                                "HABILITATION_STATUT_MODIFIE", ancien.name(), modifiee.getStatut().name())
                        .thenReturn(modifiee));
    }

    /** NOT-01 : l'intéressé est prévenu de la décision (texte dans MessagesNeutres). */
    private Mono<HabilitationDetaillee> notifier(Habilitation h, boolean reactivation, String motif) {
        return evenements.publier(new HabilitationDecidee(h.getId(), h.getUtilisateurId(), h.getType(), h.getStatut(),
                        reactivation, motif, h.getDateExpiration()))
                .then(detailler(List.of(h)).map(List::getFirst));
    }

    private Mono<List<HabilitationDetaillee>> detailler(List<Habilitation> liste) {
        List<Long> ids = liste.stream().map(Habilitation::getUtilisateurId).filter(Objects::nonNull).distinct().toList();
        return utilisateurs.findAllById(ids).collectMap(Utilisateur::getId, Function.identity())
                .map(parId -> liste.stream().map(h -> new HabilitationDetaillee(h, parId.get(h.getUtilisateurId())))
                        .collect(Collectors.toList()));
    }
}
