package com.yowyob.proxymedoc.application.service;

import java.util.Objects;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.MembreOfficineRepositoryPort;
import com.yowyob.proxymedoc.domain.model.ContexteActif;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Bloc 1 — IDN-08 : applique le contexte choisi au profil, à chaque requête (aucun cache : un
 * membre retiré perd l'accès à l'officine dès la requête suivante, IDN-07).
 *
 * <ul>
 *   <li>pas de contexte choisi : le profil tel qu'enregistré ;</li>
 *   <li>{@code PATIENT} : un pharmacien agit comme patient ;</li>
 *   <li>{@code OFFICINE:<id>} : l'officine qu'il a ouverte, ou une officine dont il est membre actif
 *       (rôle PHARMACIE, rôle dans l'officine titulaire ou préparateur).</li>
 * </ul>
 * Un contexte devenu invalide (membre retiré) retombe sur le contexte par défaut. Les médecins et
 * administrateurs n'ont que leur propre contexte.
 */
@Component
public class ResolutionContexte {

    private final MembreOfficineRepositoryPort membres;

    public ResolutionContexte(MembreOfficineRepositoryPort membres) {
        this.membres = membres;
    }

    public Mono<Utilisateur> appliquer(Utilisateur compte) {
        if (compte == null) {
            return Mono.empty();
        }
        ContexteActif contexte = ContexteActif.lire(compte.getContexteActif());
        if (contexte == null || !peutChangerDeContexte(compte)) {
            return Mono.just(compte);
        }
        if (contexte.estPatient()) {
            return Mono.just(compte.getRole() == Role.PATIENT ? compte : compte.enContexte(Role.PATIENT, null, null));
        }
        if (estFondateur(compte, contexte.pharmacieId())) {
            return Mono.just(compte);
        }
        return membres.actif(compte.getId(), contexte.pharmacieId())
                .map(m -> compte.enContexte(Role.PHARMACIE, m.getPharmacieId(), m.getRole()))
                .defaultIfEmpty(compte);
    }

    /** Patients et pharmaciens : seuls comptes qui peuvent appartenir à une officine. */
    public static boolean peutChangerDeContexte(Utilisateur compte) {
        Role r = compte.roleDuCompte();
        return r == Role.PATIENT || r == Role.PHARMACIE;
    }

    /** Titulaire qui a ouvert cette officine (porté par le profil). */
    public static boolean estFondateur(Utilisateur compte, Long pharmacieId) {
        return compte.roleDuCompte() == Role.PHARMACIE && compte.pharmacieDuCompte() != null
                && Objects.equals(compte.pharmacieDuCompte(), pharmacieId);
    }
}
