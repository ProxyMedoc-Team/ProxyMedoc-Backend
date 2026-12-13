package com.yowyob.proxymedoc.application.port.out;

import java.util.UUID;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import reactor.core.publisher.Mono;

/** Une pharmacie = une ORGANIZATION du Kernel. */
public interface OrganisationKernelPort {

    /**
     * Crée l'organisation de la pharmacie au nom du pharmacien (jeton {@code bearer}).
     *
     * @return l'id de l'organisation ; vide si le Kernel n'est pas configuré ou a refusé (la
     *         pharmacie fonctionne quand même, la synchronisation pourra être refaite)
     */
    Mono<UUID> creer(Pharmacie pharmacie, String bearer);
}
