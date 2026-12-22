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

    /** IDN-01 : canal de vérification du contact. */
    enum Canal { EMAIL, TELEPHONE }

    /**
     * IDN-01 : vérification envoyée. Par téléphone, {@code defi} est à renvoyer avec le code reçu ;
     * par email, le lien reçu suffit ({@code defi} vide). {@code codeDev} n'est rempli qu'en mode
     * développement (pas de SMS ni d'email réels), jamais avec le Kernel.
     */
    record Verification(Canal canal, String defi, Integer expireDansSecondes, String codeDev) {
    }

    /**
     * IDN-01 : (re)envoie la vérification du contact : lien par email, code OTP par SMS. Le jeton
     * d'accès est relayé s'il est fourni (facultatif : un email non vérifié empêche de se connecter).
     */
    Mono<Verification> envoyerVerification(Canal canal, String destinataire, String accessToken);

    /**
     * IDN-01 : confirme le contact. Email : {@code preuve} = jeton du lien reçu. Téléphone :
     * {@code preuve} = défi renvoyé par {@link #envoyerVerification} et {@code code} = code reçu.
     * Preuve invalide ou expirée : {@code IllegalArgumentException} (400).
     */
    Mono<Void> confirmerVerification(Canal canal, String preuve, String code, String accessToken);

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
