package com.yowyob.proxymedoc.application.port.in;

import java.time.LocalDate;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Bloc 7 — CNF-03 : exports CSV de l'officine du contexte actif, réservés au titulaire. Jamais
 * d'export global : uniquement les données de sa propre officine.
 */
public interface ExportsOfficineUseCase {

    Mono<String> stockCsv(Utilisateur titulaire);

    /** Bornes incluses, facultatives ; {@code du} après {@code au} → 400. */
    Mono<String> recusCsv(Utilisateur titulaire, LocalDate du, LocalDate au);
}
