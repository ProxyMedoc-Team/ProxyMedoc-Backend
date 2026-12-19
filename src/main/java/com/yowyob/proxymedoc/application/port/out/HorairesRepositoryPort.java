package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import com.yowyob.proxymedoc.domain.model.HoraireException;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface HorairesRepositoryPort {

    Flux<PlageHoraire> plages(Long pharmacieId);

    Flux<PlageHoraire> plages(Collection<Long> pharmacieIds);

    /** Remplace toute la semaine de l'officine (à appeler dans une transaction). */
    Flux<PlageHoraire> remplacerPlages(Long pharmacieId, List<PlageHoraire> plages);

    Flux<HoraireException> exceptions(Long pharmacieId, LocalDate depuis, LocalDate jusqua);

    /** Exceptions de toutes les officines pour ce jour. */
    Flux<HoraireException> exceptionsDu(LocalDate date);

    Mono<HoraireException> exception(Long pharmacieId, LocalDate date);

    Mono<HoraireException> exceptionParId(Long id);

    Mono<HoraireException> enregistrer(HoraireException exception);

    Mono<Void> supprimer(HoraireException exception);
}
