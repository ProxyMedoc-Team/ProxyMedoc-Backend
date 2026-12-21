package com.yowyob.proxymedoc.application.service;

import java.util.Arrays;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import com.yowyob.proxymedoc.application.port.out.HabilitationPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/**
 * Bloc 1 — IDN-07 : contrôle d'accès par objet, commun à tous les blocs. Une seule question :
 * « cet acteur peut-il faire cette action sur cet objet ? ».
 *
 * <ul>
 *   <li>rôle insuffisant, habilitation absente, suspendue ou expirée → 403 ({@link AccesRefuseException}) ;</li>
 *   <li>objet d'un tiers → 404 ({@link RessourceMasqueeException}) : on ne révèle pas son existence ;</li>
 *   <li>chaque refus est journalisé (acteur, action, route) par le gestionnaire d'erreurs de l'API.</li>
 * </ul>
 *
 * Les vérifications qui ne lisent que l'acteur et l'objet sont statiques (utilisables partout sans
 * injection) ; celle de l'habilitation passe par {@link HabilitationPort}.
 *
 * Rien n'est mis en cache : le profil (rôle, rattachement à l'officine) est relu à chaque requête
 * et l'habilitation à chaque action, si bien qu'un retrait de droit s'applique immédiatement (exigence
 * IDN-07 : moins de 60 secondes).
 */
@Component
public class ControleAcces {

    private final HabilitationPort habilitations;

    public ControleAcces(HabilitationPort habilitations) {
        this.habilitations = habilitations;
    }

    /** L'acteur a l'un de ces rôles ; sinon 403. */
    public static Mono<Utilisateur> exigerRole(Utilisateur acteur, String action, Role... roles) {
        if (acteur != null && Arrays.asList(roles).contains(acteur.getRole())) {
            return Mono.just(acteur);
        }
        return Mono.error(new AccesRefuseException(message(action, roles)));
    }

    /**
     * Membre actif d'une officine : rôle PHARMACIE et rattaché à une officine. Renvoie l'id de
     * l'officine ; sinon 403.
     */
    public static Mono<Long> exigerOfficine(Utilisateur acteur, String action) {
        if (acteur != null && acteur.getRole() == Role.PHARMACIE && acteur.getPharmacieId() != null) {
            return Mono.just(acteur.getPharmacieId());
        }
        return Mono.error(new AccesRefuseException("Réservé aux pharmaciens rattachés à une pharmacie (" + action + ")"));
    }

    /**
     * IDN-06 : titulaire de son officine (celui qui l'a ouverte ou un membre invité comme titulaire).
     * Renvoie l'id de l'officine ; un préparateur reçoit 403.
     */
    public static Mono<Long> exigerTitulaire(Utilisateur acteur, String action) {
        return exigerOfficine(acteur, action).flatMap(id -> acteur.estTitulaire()
                ? Mono.just(id)
                : Mono.error(new AccesRefuseException("Réservé au pharmacien titulaire (" + action + ")")));
    }

    /** L'acteur est membre de cette officine. */
    public static boolean estMembre(Utilisateur acteur, Long pharmacieId) {
        return acteur != null && acteur.gere(pharmacieId);
    }

    /**
     * L'objet existe et la règle autorise l'acteur ; sinon 404 (« libelle introuvable »), que l'objet
     * soit absent ou celui d'un tiers.
     */
    public static <T> Mono<T> exigerAcces(Mono<T> objet, Utilisateur acteur, BiPredicate<Utilisateur, T> regle,
                                   String action, String libelle) {
        return exigerAccesAsync(objet, acteur, (u, o) -> Mono.just(regle.test(u, o)), action, libelle);
    }

    /** Variante dont la règle doit lire d'autres données (partage d'ordonnance, appartenance…). */
    public static <T> Mono<T> exigerAccesAsync(Mono<T> objet, Utilisateur acteur,
                                        BiFunction<Utilisateur, T, Mono<Boolean>> regle,
                                        String action, String libelle) {
        return objet
                .switchIfEmpty(Mono.error(new IntrouvableException(libelle + " introuvable")))
                .flatMap(o -> regle.apply(acteur, o)
                        .defaultIfEmpty(false)
                        .flatMap(autorise -> autorise
                                ? Mono.just(o)
                                : Mono.error(new RessourceMasqueeException(libelle + " introuvable", action))));
    }

    /** Habilitation professionnelle valide (non suspendue, non expirée), relue à chaque appel ; sinon 403. */
    public Mono<Utilisateur> exigerHabilitation(Utilisateur acteur, TypeHabilitation type, String action) {
        Mono<Boolean> valide = type == TypeHabilitation.MEDECIN
                ? habilitations.estMedecinHabilite(acteur)
                : habilitations.estPharmacienHabilite(acteur);
        return valide.defaultIfEmpty(false).flatMap(ok -> ok
                ? Mono.just(acteur)
                : Mono.error(new AccesRefuseException("Votre habilitation " + (type == TypeHabilitation.MEDECIN
                        ? "de prescripteur" : "de pharmacien titulaire") + " n'est pas valide : " + action + " impossible")));
    }

    /** Administrateur ; sinon 403. */
    public static Mono<Utilisateur> exigerAdmin(Utilisateur acteur, String action) {
        return exigerRole(acteur, action, Role.ADMIN);
    }

    private static String message(String action, Role... roles) {
        if (roles.length == 1) {
            return switch (roles[0]) {
                case PATIENT -> "Réservé aux patients";
                case MEDECIN -> "Réservé aux médecins";
                case PHARMACIE -> "Réservé aux pharmaciens";
                case ADMIN -> "Réservé aux administrateurs";
            };
        }
        return "Action non autorisée pour votre profil (" + action + ")";
    }
}
