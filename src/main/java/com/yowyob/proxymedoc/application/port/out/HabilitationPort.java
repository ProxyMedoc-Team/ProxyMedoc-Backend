package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Habilitations professionnelles (IDN-04/05), fournies par le bloc Comptes et droits. Le rôle
 * MEDECIN ne suffit pas pour prescrire : l'habilitation est relue à chaque émission.
 */
public interface HabilitationPort {

    Mono<Boolean> estMedecinHabilite(Utilisateur medecin);
}
