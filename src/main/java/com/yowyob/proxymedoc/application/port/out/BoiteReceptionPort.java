package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.NotificationRecue;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Boîte de réception d'un compte (NOT-02) : la source qui fait foi (Kernel, ou table locale en développement). */
public interface BoiteReceptionPort {

    /**
     * Le compte qui lit sa boîte.
     *
     * @param jeton jeton d'accès de la requête (le Kernel identifie le lecteur par ce jeton)
     */
    record Lecteur(Utilisateur utilisateur, String jeton) {
    }

    /** Les plus récentes d'abord. */
    Mono<Page<NotificationRecue>> page(Lecteur lecteur, boolean nonLuesSeulement, Pagination pagination);

    Mono<Long> nombreNonLues(Lecteur lecteur);

    /**
     * Marque comme lue. {@code true} aussi si elle l'était déjà ; {@code false} si elle n'existe
     * pas ou appartient à un autre compte.
     */
    Mono<Boolean> marquerLue(Lecteur lecteur, String id);

    /** Renvoie le nombre de notifications passées à « lue ». */
    Mono<Long> marquerToutesLues(Lecteur lecteur);
}
