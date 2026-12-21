package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface PharmacieRepositoryPort {
    Mono<Pharmacie> findById(Long id);
    Flux<Pharmacie> findAll();
    Flux<Pharmacie> findAllById(Iterable<Long> ids);
    Flux<Pharmacie> findByStatut(StatutPharmacie statut);
    Mono<Long> count();
    Mono<Long> countByStatut(StatutPharmacie statut);
    Mono<Pharmacie> save(Pharmacie pharmacie);

    /** PHA-01 : demandes d'ouverture faites par ce compte, les plus récentes d'abord. */
    Flux<Pharmacie> parDemandeur(Long demandeurId);

    /** PHA-02 : statut null = toutes ; les plus anciennes d'abord. */
    Mono<Page<Pharmacie>> parStatut(StatutPharmacie statut, Pagination pagination);

    /**
     * Change le statut seulement s'il vaut encore {@code attendu} : de deux décisions simultanées,
     * une seule gagne. Faux si l'officine a changé de statut entre-temps.
     */
    Mono<Boolean> changerStatut(Long id, StatutPharmacie attendu, StatutPharmacie nouveau, String motif,
                                Long auteurId, LocalDateTime date);
}
