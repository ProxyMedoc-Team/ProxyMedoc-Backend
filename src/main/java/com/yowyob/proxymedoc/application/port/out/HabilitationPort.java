package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Habilitations professionnelles (IDN-04/05), fournies par le bloc Comptes et droits. Le rôle seul
 * ne suffit pas : l'habilitation (validée, non suspendue, non expirée) est relue à chaque action, si
 * bien qu'une suspension ou une expiration bloque immédiatement.
 */
public interface HabilitationPort {

    /** Bloc 3 : un médecin ne prescrit que s'il est habilité. */
    Mono<Boolean> estMedecinHabilite(Utilisateur medecin);

    /** Bloc 4 : seul un pharmacien titulaire habilité délivre. */
    Mono<Boolean> estPharmacienHabilite(Utilisateur pharmacien);
}
