package com.yowyob.proxymedoc.application.port.out;

import reactor.core.publisher.Mono;

/**
 * Comptes utilisateurs gérés par le Kernel AUTH (inscription, connexion). Le backend relaie ces
 * appels avec sa clé d'application : le navigateur ne la voit jamais.
 */
public interface IdentiteKernelPort {

    record Jetons(String accessToken, String refreshToken) {
    }

    record NouveauCompte(String prenom, String nom, String email, String telephone, String motDePasse) {
    }

    /** Vrai si la clé d'application Kernel est configurée. */
    boolean disponible();

    Mono<Jetons> connexion(String email, String motDePasse);

    /** Crée le compte Kernel puis renvoie ses jetons (connexion immédiate). */
    Mono<Jetons> inscription(NouveauCompte compte);

    /**
     * IDN-02 : nouveaux jetons à partir du jeton de rafraîchissement (qui peut lui-même être
     * renouvelé). Jeton inconnu, expiré ou révoqué : {@code IdentifiantsInvalidesException} (401).
     */
    Mono<Jetons> rafraichir(String refreshToken);

    /**
     * IDN-02 : révoque le jeton de rafraîchissement. Sans effet s'il est déjà invalide (la
     * déconnexion réussit toujours). Le jeton d'accès, de courte durée, expire de lui-même.
     */
    Mono<Void> deconnexion(String accessToken, String refreshToken);

    /**
     * Email du compte connecté, lu auprès du service d'identité quand le jeton ne le porte pas (le
     * jeton du Kernel n'a pas de champ email). Vide s'il est introuvable.
     */
    default Mono<String> emailDuCompte(String jeton) {
        return Mono.empty();
    }
}
