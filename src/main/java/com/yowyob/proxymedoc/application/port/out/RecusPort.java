package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDate;
import com.yowyob.proxymedoc.domain.model.LigneRecu;
import reactor.core.publisher.Flux;

/**
 * Reçus lus par les exports du bloc 7 (CNF-01, CNF-03). Le bloc 4 (REG-*) en fournit
 * l'implémentation ; en attendant, un adaptateur vide répond (aucun reçu).
 */
public interface RecusPort {

    Flux<LigneRecu> duPatient(Long patientId);

    /** Bornes incluses ; null = sans borne. */
    Flux<LigneRecu> deLOfficine(Long pharmacieId, LocalDate du, LocalDate au);
}
