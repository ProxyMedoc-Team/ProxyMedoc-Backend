package com.yowyob.proxymedoc.adapter.out.recus;

import java.time.LocalDate;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.RecusPort;
import com.yowyob.proxymedoc.domain.model.LigneRecu;
import reactor.core.publisher.Flux;

/**
 * Tant que le bloc 4 (REG-*) n'émet pas de reçus : aucun reçu. Le bloc 4 fournit son propre
 * {@link RecusPort} (sur sa table des reçus) et supprime cette classe ; le bloc 7 ne change pas.
 */
@Component
class RecusEnAttenteAdapter implements RecusPort {

    @Override
    public Flux<LigneRecu> duPatient(Long patientId) {
        return Flux.empty();
    }

    @Override
    public Flux<LigneRecu> deLOfficine(Long pharmacieId, LocalDate du, LocalDate au) {
        return Flux.empty();
    }
}
