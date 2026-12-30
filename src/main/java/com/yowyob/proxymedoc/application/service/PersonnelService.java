package com.yowyob.proxymedoc.application.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.in.PersonnelUseCase;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutMembre;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PersonnelInvite;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PersonnelRejoint;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PersonnelRetire;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Bloc 1 — IDN-06 : le titulaire invite son personnel par email, avec un rôle (titulaire ou
 * préparateur), et peut le retirer. L'invité accepte ou refuse ; tant qu'il n'a pas accepté, il n'a
 * aucun droit sur l'officine. Chaque action reste attribuée à un compte personnel (D11 : pas de
 * code de session partagé).
 */
@Service
public class PersonnelService implements PersonnelUseCase {

    /** Invitations en attente et membres actifs par officine, hors titulaire fondateur. */
    public static final int MEMBRES_MAX = 20;

    private final MembreOfficineRepositoryPort membres;
    private final UtilisateurRepositoryPort utilisateurs;
    private final PharmacieRepositoryPort pharmacies;
    private final EvenementsPort evenements;
    private final AuditMetier audit;

    public PersonnelService(MembreOfficineRepositoryPort membres, UtilisateurRepositoryPort utilisateurs,
                            PharmacieRepositoryPort pharmacies, EvenementsPort evenements, AuditMetier audit) {
        this.audit = audit;
        this.membres = membres;
        this.utilisateurs = utilisateurs;
        this.pharmacies = pharmacies;
        this.evenements = evenements;
    }

    @Override
    public Mono<List<Membre>> personnel(Utilisateur titulaire) {
        return ControleAcces.exigerTitulaire(titulaire, "voir le personnel").flatMap(this::personnelDe);
    }

    private Mono<List<Membre>> personnelDe(Long pharmacieId) {
        Mono<List<Utilisateur>> fondateurs = utilisateurs.findByPharmacieId(pharmacieId)
                .filter(u -> u.getRole() == Role.PHARMACIE)
                .collectList();
        Mono<List<MembreOfficine>> enCours = membres.enCoursDe(pharmacieId).collectList();
        return Mono.zip(fondateurs, enCours).flatMap(t -> utilisateurs
                .findAllById(t.getT2().stream().map(MembreOfficine::getUtilisateurId).filter(Objects::nonNull).toList())
                .collectMap(Utilisateur::getId, Function.identity())
                .map(comptes -> {
                    List<Membre> liste = new ArrayList<>();
                    t.getT1().forEach(u -> liste.add(new Membre(null, null, u, RoleOfficine.TITULAIRE, StatutMembre.ACTIF, true)));
                    t.getT2().forEach(m -> liste.add(membre(m, comptes)));
                    return liste;
                }));
    }

    private static Membre membre(MembreOfficine m, Map<Long, Utilisateur> comptes) {
        return new Membre(m.getId(), m, m.getUtilisateurId() == null ? null : comptes.get(m.getUtilisateurId()),
                m.getRole(), m.getStatut(), false);
    }

    @Override
    @Transactional
    public Mono<Membre> inviter(Utilisateur titulaire, String email, String role) {
        return ControleAcces.exigerTitulaire(titulaire, "inviter du personnel").flatMap(pharmacieId -> {
            MembreOfficine invitation = MembreOfficine.inviter(pharmacieId, email, RoleOfficine.lire(role),
                    titulaire.getId(), LocalDateTime.now());
            return utilisateurs.findByEmail(invitation.getEmail())
                    .map(java.util.Optional::of)
                    .defaultIfEmpty(java.util.Optional.empty())
                    .flatMap(compte -> {
                        compte.ifPresent(c -> verifierInvitable(c, pharmacieId));
                        return membres.enCours(pharmacieId, invitation.getEmail())
                                .flatMap(deja -> Mono.<MembreOfficine>error(new TransitionInterditeException(deja.estActif()
                                        ? "Cette personne fait déjà partie du personnel"
                                        : "Une invitation est déjà en attente pour cet email")))
                                .then(membres.enCoursDe(pharmacieId).count())
                                .flatMap(n -> n >= MEMBRES_MAX
                                        ? Mono.<MembreOfficine>error(new TransitionInterditeException(
                                                "Au plus " + MEMBRES_MAX + " membres et invitations par officine"))
                                        : membres.save(invitation))
                                .flatMap(saved -> pharmacies.findById(pharmacieId)
                                        .map(Pharmacie::getNom).defaultIfEmpty("une officine")
                                        .flatMap(nom -> compte
                                                .map(c -> evenements.publier(new PersonnelInvite(c.getId(), pharmacieId,
                                                        nom, saved.getRole())))
                                                .orElse(Mono.empty()))
                                        .thenReturn(new Membre(saved.getId(), saved, compte.orElse(null),
                                                saved.getRole(), saved.getStatut(), false)));
                    });
        });
    }

    /** Patients et pharmaciens seulement ; pas le fondateur de l'officine lui-même. */
    private static void verifierInvitable(Utilisateur compte, Long pharmacieId) {
        if (!ResolutionContexte.peutChangerDeContexte(compte)) {
            throw new TransitionInterditeException("Ce compte (médecin ou administrateur) ne peut pas rejoindre une officine");
        }
        if (ResolutionContexte.estFondateur(compte, pharmacieId)) {
            throw new TransitionInterditeException("Cette personne est déjà titulaire de l'officine");
        }
    }

    @Override
    @Transactional
    public Mono<Void> retirer(Utilisateur titulaire, Long membreId) {
        return ControleAcces.exigerTitulaire(titulaire, "retirer du personnel").flatMap(pharmacieId ->
                ControleAcces.exigerAcces(membres.findById(membreId), titulaire,
                                (u, m) -> Objects.equals(m.getPharmacieId(), pharmacieId), "retirer du personnel", "Membre")
                        .flatMap(m -> {
                            StatutMembre nouveau = m.statutApresRetrait();
                            return membres.changerStatut(m.getId(), m.getStatut(), nouveau, null, titulaire.getId(), LocalDateTime.now())
                                    .flatMap(ok -> ok ? Mono.just(m) : Mono.<MembreOfficine>error(dejaTraitee()))
                                    .flatMap(x -> audit.enregistrer(titulaire, "OFFICINE", pharmacieId, "MEMBRE_OFFICINE",
                                            m.getId(), "PERSONNEL_RETIRE", m.getStatut().name(), nouveau.name()).thenReturn(x))
                                    .flatMap(x -> nouveau == StatutMembre.RETIRE
                                            ? pharmacies.findById(pharmacieId).map(Pharmacie::getNom).defaultIfEmpty("l'officine")
                                                    .flatMap(nom -> evenements.publier(new PersonnelRetire(m.getUtilisateurId(),
                                                            pharmacieId, nom)))
                                            : Mono.empty());
                        }))
                .then();
    }

    @Override
    public Mono<List<Invitation>> mesInvitations(Utilisateur compte) {
        if (compte == null) {
            return Mono.just(List.of());
        }
        return avecNoms(membres.invitationsPour(compte.getId(), compte.getEmail()).filter(m -> m.estPour(compte)));
    }

    @Override
    @Transactional
    public Mono<Invitation> accepter(Utilisateur compte, Long invitationId) {
        return invitation(compte, invitationId, "accepter une invitation").flatMap(m -> {
            m.verifierInvitation();
            verifierInvitable(compte, m.getPharmacieId());
            LocalDateTime maintenant = LocalDateTime.now();
            return membres.changerStatut(m.getId(), StatutMembre.INVITE, StatutMembre.ACTIF, compte.getId(), null, maintenant)
                    .flatMap(ok -> ok ? membres.findById(m.getId()) : Mono.error(dejaTraitee()))
                    .flatMap(actif -> evenements.publier(new PersonnelRejoint(actif.getPharmacieId(),
                                    compte.nomAffiche(), actif.getRole()))
                            .then(avecNom(actif)));
        });
    }

    @Override
    @Transactional
    public Mono<Invitation> refuser(Utilisateur compte, Long invitationId) {
        return invitation(compte, invitationId, "refuser une invitation").flatMap(m -> {
            m.verifierInvitation();
            return membres.changerStatut(m.getId(), StatutMembre.INVITE, StatutMembre.REFUSE, compte.getId(), null, LocalDateTime.now())
                    .flatMap(ok -> ok ? membres.findById(m.getId()) : Mono.error(dejaTraitee()))
                    .flatMap(this::avecNom);
        });
    }

    /** Invitation adressée à ce compte ; sinon 404 (on ne révèle pas les invitations des autres). */
    private Mono<MembreOfficine> invitation(Utilisateur compte, Long id, String action) {
        return ControleAcces.exigerAcces(membres.findById(id), compte, (u, m) -> m.estPour(u), action, "Invitation");
    }

    private Mono<Invitation> avecNom(MembreOfficine m) {
        return avecNoms(Flux.just(m)).map(List::getFirst);
    }

    private Mono<List<Invitation>> avecNoms(Flux<MembreOfficine> flux) {
        return flux.collectList().flatMap(liste -> pharmacies
                .findAllById(liste.stream().map(MembreOfficine::getPharmacieId).distinct().toList())
                .collectMap(Pharmacie::getId, Pharmacie::getNom)
                .map(noms -> liste.stream().map(m -> new Invitation(m, noms.get(m.getPharmacieId()))).toList()));
    }

    private static TransitionInterditeException dejaTraitee() {
        return new TransitionInterditeException("Cette invitation vient d'être traitée");
    }

}
