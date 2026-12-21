package com.yowyob.proxymedoc.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.ContextesUseCase;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.domain.model.ContexteActif;
import com.yowyob.proxymedoc.domain.model.MembreOfficine;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Bloc 1 — IDN-08 : un compte patient ou pharmacien choisit l'espace dans lequel il agit : patient,
 * l'officine qu'il a ouverte, ou une officine dont il est membre actif. Le choix est enregistré sur
 * le compte ; {@link ResolutionContexte} l'applique à chaque requête.
 */
@Service
public class ContexteService implements ContextesUseCase {

    private final UtilisateurRepositoryPort utilisateurs;
    private final MembreOfficineRepositoryPort membres;
    private final PharmacieRepositoryPort pharmacies;
    private final ResolutionContexte resolution;

    public ContexteService(UtilisateurRepositoryPort utilisateurs, MembreOfficineRepositoryPort membres,
                           PharmacieRepositoryPort pharmacies, ResolutionContexte resolution) {
        this.utilisateurs = utilisateurs;
        this.membres = membres;
        this.pharmacies = pharmacies;
        this.resolution = resolution;
    }

    @Override
    public Mono<List<Contexte>> contextes(Utilisateur courant) {
        if (courant == null) {
            return Mono.error(new AccesRefuseException("Profil ProxyMédoc requis"));
        }
        if (!ResolutionContexte.peutChangerDeContexte(courant)) {
            // Médecin, administrateur : un seul contexte, le leur.
            return Mono.just(List.of(new Contexte(courant.getRole(), null, null, null, null, true)));
        }
        return membres.actifsDe(courant.getId()).collectList().flatMap(appartenances -> {
            List<Long> ids = new ArrayList<>();
            if (courant.roleDuCompte() == Role.PHARMACIE && courant.pharmacieDuCompte() != null) {
                ids.add(courant.pharmacieDuCompte());
            }
            appartenances.stream().map(MembreOfficine::getPharmacieId).filter(id -> !ids.contains(id)).forEach(ids::add);
            return pharmacies.findAllById(ids).collectMap(Pharmacie::getId, Function.identity())
                    .map(officines -> liste(courant, ids, appartenances, officines));
        });
    }

    private static List<Contexte> liste(Utilisateur courant, List<Long> ids, List<MembreOfficine> appartenances,
                                        Map<Long, Pharmacie> officines) {
        List<Contexte> liste = new ArrayList<>();
        liste.add(new Contexte(Role.PATIENT, null, null, null, null, courant.getRole() == Role.PATIENT));
        for (Long id : ids) {
            Pharmacie p = officines.get(id);
            if (p == null) {
                continue;
            }
            RoleOfficine role = ResolutionContexte.estFondateur(courant, id) ? RoleOfficine.TITULAIRE
                    : appartenances.stream().filter(m -> Objects.equals(m.getPharmacieId(), id))
                            .map(MembreOfficine::getRole).findFirst().orElse(RoleOfficine.PREPARATEUR);
            boolean actif = courant.getRole() == Role.PHARMACIE && Objects.equals(courant.getPharmacieId(), id);
            liste.add(new Contexte(Role.PHARMACIE, id, p.getNom(), p.getStatut(), role, actif));
        }
        return liste;
    }

    @Override
    public Mono<Utilisateur> choisir(Utilisateur courant, Long pharmacieId) {
        if (courant == null) {
            return Mono.error(new AccesRefuseException("Profil ProxyMédoc requis"));
        }
        if (!ResolutionContexte.peutChangerDeContexte(courant)) {
            return Mono.error(new AccesRefuseException("Ce compte n'a qu'un seul contexte"));
        }
        Mono<ContexteActif> contexte = pharmacieId == null
                ? Mono.just(ContexteActif.PATIENT)
                : ResolutionContexte.estFondateur(courant, pharmacieId)
                        ? Mono.just(ContexteActif.officine(pharmacieId))
                        : membres.actif(courant.getId(), pharmacieId)
                                .map(m -> ContexteActif.officine(pharmacieId))
                                // Officine dont il n'est pas membre : 404, comme une officine absente (IDN-07).
                                .switchIfEmpty(Mono.error(new RessourceMasqueeException("Officine introuvable",
                                        "choisir le contexte")));
        return contexte.flatMap(c -> utilisateurs.findById(courant.getId())
                        .switchIfEmpty(Mono.error(new IntrouvableException("Profil introuvable")))
                        .flatMap(compte -> {
                            // Le compte enregistré, jamais la vue du contexte précédent.
                            compte.setContexteActif(c.valeur());
                            return utilisateurs.save(compte);
                        }))
                .flatMap(resolution::appliquer);
    }
}
