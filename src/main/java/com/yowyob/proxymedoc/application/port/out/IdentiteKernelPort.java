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
}
