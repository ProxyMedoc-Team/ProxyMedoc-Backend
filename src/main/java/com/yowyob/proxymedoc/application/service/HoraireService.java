package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase;
import com.yowyob.proxymedoc.application.port.out.GardeRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.HorairesRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.EtatOuverture;
import com.yowyob.proxymedoc.domain.model.Garde;
import com.yowyob.proxymedoc.domain.model.HoraireException;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import com.yowyob.proxymedoc.domain.model.StatutGarde;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.GardeDecidee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.GardeDemandee;
import com.yowyob.proxymedoc.domain.service.CalculOuverture;
import reactor.core.publisher.Mono;

@Service
public class HoraireService implements HorairesUseCase {

    /** Exceptions montrées au public : les 60 prochains jours. */
    static final int JOURS_EXCEPTIONS = 60;
    /** Une exception se déclare au plus un an à l'avance. */
    static final int JOURS_EXCEPTION_MAX = 366;

    private final HorairesRepositoryPort horaires;
    private final GardeRepositoryPort gardes;
    private final PharmacieRepositoryPort pharmacies;
    private final EvenementsPort evenements;
    private final AuditMetier audit;

    public HoraireService(HorairesRepositoryPort horaires, GardeRepositoryPort gardes, PharmacieRepositoryPort pharmacies,
                          EvenementsPort evenements, AuditMetier audit) {
        this.audit = audit;
        this.horaires = horaires;
        this.gardes = gardes;
        this.pharmacies = pharmacies;
        this.evenements = evenements;
    }

    // ------------------------------------------------------------------ horaires (PHA-04)

    @Override
    public Mono<Horaires> horairesPublics(Long pharmacieId) {
        return pharmacies.findById(pharmacieId)
                .filter(Pharmacie::estValidee)
                .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable")))
                .flatMap(p -> horairesDe(p.getId(), false));
    }

    @Override
    public Mono<Horaires> mesHoraires(Utilisateur pharmacien) {
        return OffreService.pharmacieDe(pharmacien).flatMap(id -> horairesDe(id, true));
    }

    @Override
    @Transactional
    public Mono<Horaires> definirSemaine(Utilisateur pharmacien, List<PlageHoraire> plages) {
        List<PlageHoraire> liste = plages == null ? List.of() : plages.stream().filter(Objects::nonNull).toList();
        try {
            PlageHoraire.verifierSemaine(liste);
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
        return OffreService.pharmacieDe(pharmacien)
                .flatMap(id -> horaires.remplacerPlages(id, liste).then(horairesDe(id, true)));
    }

    @Override
    @Transactional
    public Mono<HoraireException> definirException(Utilisateur pharmacien, ExceptionDemandee d) {
        return OffreService.pharmacieDe(pharmacien).flatMap(id -> {
            if (d == null) {
                return Mono.error(new IllegalArgumentException("Exception requise"));
            }
            HoraireException nouvelle = HoraireException.de(id, d.date(), d.fermee(), d.ouverture(), d.fermeture(), d.libelle());
            LocalDate aujourdhui = CalculOuverture.maintenant().toLocalDate();
            if (d.date().isBefore(aujourdhui) || d.date().isAfter(aujourdhui.plusDays(JOURS_EXCEPTION_MAX))) {
                return Mono.error(new IllegalArgumentException("La date doit être comprise entre aujourd'hui et dans un an"));
            }
            return horaires.exception(id, d.date())
                    .doOnNext(existante -> nouvelle.setId(existante.getId()))
                    .then(Mono.defer(() -> horaires.enregistrer(nouvelle)));
        });
    }

    @Override
    @Transactional
    public Mono<Void> supprimerException(Utilisateur pharmacien, Long id) {
        return OffreService.pharmacieDe(pharmacien).flatMap(pharmacieId -> ControleAcces.exigerAcces(
                        horaires.exceptionParId(id), pharmacien, (u, e) -> Objects.equals(e.getPharmacieId(), pharmacieId),
                        "supprimer une exception d'horaires", "Exception")
                .flatMap(horaires::supprimer));
    }

    private Mono<Horaires> horairesDe(Long pharmacieId, boolean proprietaire) {
        LocalDateTime maintenant = CalculOuverture.maintenant();
        LocalDate aujourdhui = maintenant.toLocalDate();
        Mono<List<PlageHoraire>> semaine = horaires.plages(pharmacieId).collectList();
        Mono<List<HoraireException>> exceptions = horaires
                .exceptions(pharmacieId, aujourdhui, aujourdhui.plusDays(proprietaire ? JOURS_EXCEPTION_MAX : JOURS_EXCEPTIONS))
                .collectList();
        Mono<List<Garde>> sesGardes = gardes.parPharmacie(pharmacieId)
                .filter(g -> proprietaire || (g.getStatut() == StatutGarde.VALIDEE && g.getFin().isAfter(maintenant)))
                .sort(Comparator.comparing(Garde::getDebut))
                .collectList();
        return Mono.zip(semaine, exceptions, sesGardes).map(t -> new Horaires(pharmacieId, t.getT1(), t.getT2(), t.getT3(),
                CalculOuverture.etat(maintenant, t.getT1(),
                        t.getT2().stream().filter(e -> e.getDateJour().equals(aujourdhui)).findFirst().orElse(null),
                        t.getT3())));
    }

    @Override
    public Mono<Map<Long, EtatOuverture>> etats(Collection<Long> pharmacieIds) {
        List<Long> ids = pharmacieIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Mono.just(Map.of());
        }
        LocalDateTime maintenant = CalculOuverture.maintenant();
        Mono<Map<Long, List<PlageHoraire>>> semaines = horaires.plages(ids)
                .collect(Collectors.groupingBy(PlageHoraire::getPharmacieId));
        Mono<Map<Long, HoraireException>> exceptions = horaires.exceptionsDu(maintenant.toLocalDate())
                .collectMap(HoraireException::getPharmacieId);
        Mono<Map<Long, List<Garde>>> enCours = gardes.chevauchant(StatutGarde.VALIDEE, maintenant, maintenant.plusSeconds(1))
                .collect(Collectors.groupingBy(Garde::getPharmacieId));
        return Mono.zip(semaines, exceptions, enCours).map(t -> {
            Map<Long, EtatOuverture> etats = new HashMap<>();
            for (Long id : ids) {
                etats.put(id, CalculOuverture.etat(maintenant, t.getT1().get(id), t.getT2().get(id), t.getT3().get(id)));
            }
            return etats;
        });
    }

    // ------------------------------------------------------------------ gardes (PHA-03)

    @Override
    @Transactional
    public Mono<Garde> demanderGarde(Utilisateur pharmacien, LocalDateTime debut, LocalDateTime fin) {
        return OffreService.pharmacieDe(pharmacien)
                .flatMap(id -> pharmacies.findById(id)
                        .switchIfEmpty(Mono.error(new IntrouvableException("Pharmacie introuvable"))))
                .flatMap(p -> {
                    if (!p.estValidee()) {
                        return Mono.error(new TransitionInterditeException("Votre officine doit d'abord être validée"));
                    }
                    Garde garde = Garde.demander(p.getId(), debut, fin, pharmacien.getId(), CalculOuverture.maintenant());
                    return gardes.parPharmacie(p.getId())
                            .filter(g -> g.getStatut() == StatutGarde.EN_ATTENTE || g.getStatut() == StatutGarde.VALIDEE)
                            .any(g -> g.chevauche(debut, fin))
                            .flatMap(conflit -> conflit
                                    ? Mono.<Garde>error(new TransitionInterditeException(
                                            "Une garde demandée ou validée couvre déjà une partie de cette période"))
                                    : gardes.save(garde))
                            .flatMap(saved -> evenements.publier(new GardeDemandee(saved.getId(), p.getId(),
                                            p.getNom(), debut, fin))
                                    .thenReturn(saved));
                });
    }

    @Override
    public Mono<List<Garde>> mesGardes(Utilisateur pharmacien) {
        return OffreService.pharmacieDe(pharmacien).flatMap(id -> gardes.parPharmacie(id).collectList());
    }

    @Override
    @Transactional
    public Mono<Garde> annulerGarde(Utilisateur pharmacien, Long id) {
        return OffreService.pharmacieDe(pharmacien).flatMap(pharmacieId -> ControleAcces.exigerAcces(
                        gardes.findById(id), pharmacien, (u, g) -> Objects.equals(g.getPharmacieId(), pharmacieId),
                        "annuler une garde", "Garde")
                .flatMap(g -> {
                    g.verifierAnnulable(CalculOuverture.maintenant());
                    return changer(g, StatutGarde.ANNULEE, null, pharmacien.getId());
                }));
    }

    @Override
    public Mono<Page<GardeDetaillee>> gardes(StatutGarde statut, Pagination pagination) {
        return gardes.parStatut(statut, pagination).flatMap(page -> detailler(page.contenu()).map(page::avec));
    }

    @Override
    @Transactional
    public Mono<GardeDetaillee> validerGarde(Utilisateur admin, Long id) {
        return trouverPourAdmin(admin, id)
                .flatMap(g -> {
                    g.verifierEnAttente();
                    return gardes.chevauchant(StatutGarde.VALIDEE, g.getDebut(), g.getFin())
                            .any(autre -> Objects.equals(autre.getPharmacieId(), g.getPharmacieId()))
                            .flatMap(conflit -> conflit
                                    ? Mono.<Garde>error(new TransitionInterditeException(
                                            "Une garde validée de cette officine couvre déjà une partie de cette période"))
                                    : changer(g, StatutGarde.VALIDEE, null, admin.getId()));
                })
                .flatMap(g -> auditerDecision(admin, g, "GARDE_VALIDEE").thenReturn(g))
                .flatMap(g -> evenements.publier(new GardeDecidee(g.getId(), g.getPharmacieId(), g.getDebut(),
                                g.getFin(), true, null))
                        .then(detailler(List.of(g)).map(List::getFirst)));
    }

    @Override
    @Transactional
    public Mono<GardeDetaillee> rejeterGarde(Utilisateur admin, Long id, String motif) {
        String m;
        try {
            m = Garde.verifierMotif(motif);
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
        return trouverPourAdmin(admin, id)
                .flatMap(g -> {
                    g.verifierEnAttente();
                    return changer(g, StatutGarde.REJETEE, m, admin.getId());
                })
                .flatMap(g -> auditerDecision(admin, g, "GARDE_REJETEE").thenReturn(g))
                .flatMap(g -> evenements.publier(new GardeDecidee(g.getId(), g.getPharmacieId(), g.getDebut(),
                                g.getFin(), false, m))
                        .then(detailler(List.of(g)).map(List::getFirst)));
    }

    /** AUD-01 : décision d'admin sur une garde (seule une garde en attente peut être décidée). */
    private Mono<Void> auditerDecision(Utilisateur admin, Garde g, String action) {
        return audit.enregistrer(admin, "OFFICINE", g.getPharmacieId(), "GARDE", g.getId(), action,
                StatutGarde.EN_ATTENTE.name(), g.getStatut().name());
    }

    @Override
    public Mono<List<GardeDetaillee>> deGarde(LocalDate date) {
        LocalDate jour = date != null ? date : CalculOuverture.maintenant().toLocalDate();
        return gardes.chevauchant(StatutGarde.VALIDEE, jour.atStartOfDay(), jour.plusDays(1).atStartOfDay())
                .collectList()
                .flatMap(liste -> pharmacies.findAllById(liste.stream().map(Garde::getPharmacieId).distinct().toList())
                        .filter(Pharmacie::estValidee)
                        .collectMap(Pharmacie::getId, Pharmacie::getNom)
                        .map(noms -> liste.stream()
                                .filter(g -> noms.containsKey(g.getPharmacieId()))
                                .map(g -> new GardeDetaillee(g, noms.get(g.getPharmacieId())))
                                .toList()));
    }

    // ------------------------------------------------------------------ outils

    private Mono<Garde> trouverPourAdmin(Utilisateur admin, Long id) {
        return ControleAcces.exigerAdmin(admin, "décider d'une garde")
                .then(Mono.defer(() -> gardes.findById(id).switchIfEmpty(Mono.error(new IntrouvableException("Garde introuvable")))));
    }

    /** Changement conditionnel : si un autre a décidé entre-temps, 409. */
    private Mono<Garde> changer(Garde g, StatutGarde nouveau, String motif, Long auteurId) {
        return gardes.changerStatut(g.getId(), g.getStatut(), nouveau, motif, auteurId, CalculOuverture.maintenant())
                .flatMap(ok -> ok
                        ? gardes.findById(g.getId())
                        : Mono.error(new TransitionInterditeException("Cette garde vient d'être traitée par ailleurs")));
    }

    private Mono<List<GardeDetaillee>> detailler(List<Garde> liste) {
        return pharmacies.findAllById(liste.stream().map(Garde::getPharmacieId).distinct().toList())
                .collectMap(Pharmacie::getId, Pharmacie::getNom)
                .map(noms -> liste.stream().map(g -> new GardeDetaillee(g, noms.get(g.getPharmacieId()))).toList());
    }
}
