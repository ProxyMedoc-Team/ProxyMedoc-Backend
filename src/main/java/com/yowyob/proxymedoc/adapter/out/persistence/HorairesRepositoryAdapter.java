package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.HorairesRepositoryPort;
import com.yowyob.proxymedoc.domain.model.HoraireException;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class HorairesRepositoryAdapter implements HorairesRepositoryPort {

    private final PlageHoraireR2dbcRepository plages;
    private final HoraireExceptionR2dbcRepository exceptions;

    HorairesRepositoryAdapter(PlageHoraireR2dbcRepository plages, HoraireExceptionR2dbcRepository exceptions) {
        this.plages = plages;
        this.exceptions = exceptions;
    }

    @Override
    public Flux<PlageHoraire> plages(Long pharmacieId) {
        return plages.findByPharmacieIdOrderByJourAscOuvertureAsc(pharmacieId).cast(PlageHoraire.class);
    }

    @Override
    public Flux<PlageHoraire> plages(Collection<Long> pharmacieIds) {
        return pharmacieIds.isEmpty() ? Flux.empty() : plages.findByPharmacieIdIn(pharmacieIds).cast(PlageHoraire.class);
    }

    @Override
    public Flux<PlageHoraire> remplacerPlages(Long pharmacieId, List<PlageHoraire> nouvelles) {
        return plages.deleteByPharmacieId(pharmacieId)
                .thenMany(Flux.fromIterable(nouvelles)
                        .map(p -> {
                            PlageHoraireEntity e = Entites.versEntite(p, PlageHoraireEntity.class, PlageHoraireEntity::new);
                            e.setId(null);
                            e.setPharmacieId(pharmacieId);
                            return e;
                        })
                        .concatMap(plages::save))
                .thenMany(plages(pharmacieId));
    }

    @Override
    public Flux<HoraireException> exceptions(Long pharmacieId, LocalDate depuis, LocalDate jusqua) {
        return exceptions.findByPharmacieIdAndDateJourBetweenOrderByDateJourAsc(pharmacieId, depuis, jusqua)
                .cast(HoraireException.class);
    }

    @Override
    public Flux<HoraireException> exceptionsDu(LocalDate date) {
        return exceptions.findByDateJour(date).cast(HoraireException.class);
    }

    @Override
    public Mono<HoraireException> exception(Long pharmacieId, LocalDate date) {
        return exceptions.findByPharmacieIdAndDateJour(pharmacieId, date).cast(HoraireException.class);
    }

    @Override
    public Mono<HoraireException> exceptionParId(Long id) {
        return exceptions.findById(id).cast(HoraireException.class);
    }

    @Override
    public Mono<HoraireException> enregistrer(HoraireException exception) {
        return exceptions.save(Entites.versEntite(exception, HoraireExceptionEntity.class, HoraireExceptionEntity::new))
                .cast(HoraireException.class);
    }

    @Override
    public Mono<Void> supprimer(HoraireException exception) {
        return exceptions.deleteById(exception.getId());
    }
}
