package com.yowyob.proxymedoc.application.service;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsEngagementUseCase;
import com.yowyob.proxymedoc.application.port.out.LigneReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.LigneReservation;
import com.yowyob.proxymedoc.domain.model.Reservation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** RES-05 : libère le stock et l'ordonnance pour chaque ligne d'une réservation. */
@Component
public class LiberationLignes {

    private final LigneReservationRepositoryPort lignes;
    private final StockRepositoryPort stocks;
    private final PrescriptionsEngagementUseCase engagement;

    public LiberationLignes(LigneReservationRepositoryPort lignes, StockRepositoryPort stocks,
                            @Lazy PrescriptionsEngagementUseCase engagement) {
        this.lignes = lignes;
        this.stocks = stocks;
        this.engagement = engagement;
    }

    public Mono<Boolean> exigeNouvelleRoute(Reservation r) {
        return lignes.parReservation(r.getId()).collectList()
                .map(l -> l.size() > 1 || l.stream().anyMatch(x -> x.getLignePrescriptionId() != null));
    }

    /** false : ancienne réservation sans ligne, à traiter comme avant. */
    public Mono<Boolean> liberer(Reservation r) {
        return lignes.parReservation(r.getId()).collectList()
                .flatMap(liste -> Flux.fromIterable(liste)
                        .concatMap(l -> libererLigne(r, l))
                        .then(Mono.just(!liste.isEmpty())));
    }

    private Mono<Void> libererLigne(Reservation r, LigneReservation l) {
        Mono<Void> stock = stocks.liberer(l.getMedicamentId(), r.getPharmacieId(), l.getQuantite()).then();
        if (l.getLignePrescriptionId() == null) {
            return stock;
        }
        return stock.then(Mono.defer(() -> engagement.desengager(r.getPrescriptionId(),
                l.getLignePrescriptionId(), r.getPharmacieId(), l.getQuantite())));
    }
}
