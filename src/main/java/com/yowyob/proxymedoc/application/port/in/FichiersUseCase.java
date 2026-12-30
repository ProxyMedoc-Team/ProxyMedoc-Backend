package com.yowyob.proxymedoc.application.port.in;

import java.time.Instant;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * TEC-03 : fichiers privés (ordonnances papier, pièces d'habilitation, documents d'agrément). Ils
 * ne sont jamais servis par leur chemin : après contrôle d'accès, on émet un lien signé de courte
 * durée ; chaque émission est inscrite au journal d'audit.
 */
public interface FichiersUseCase {

    record LienFichier(String url, Instant expireLe) {
    }

    /**
     * @param id {@code ordonnance-{id}}, {@code habilitation-{id}-{numero}} (pièce 1 à 3),
     *           {@code pharmacie-{id}-agrement} ou {@code pharmacie-{id}-rc}
     */
    Mono<LienFichier> lien(Utilisateur demandeur, String id);

    /** Fichier désigné par un jeton valide et non expiré ; sinon 404 (sans dire pourquoi). */
    Mono<FichierStocke> telecharger(String jeton);
}
