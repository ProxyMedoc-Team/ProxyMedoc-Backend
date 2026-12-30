package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.EntreeJournalAudit;
import com.yowyob.proxymedoc.domain.model.FiltreAudit;
import com.yowyob.proxymedoc.domain.model.Pagination;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Lecture du journal d'audit (AUD-02 et AUD-03). L'écriture passe par {@link JournalAuditPort}. */
public interface JournalAuditLecturePort {

    /** Toute la chaîne, dans l'ordre d'insertion (rang croissant). */
    Flux<EntreeJournalAudit> chaine();

    /** Empreinte enregistrée comme tête de chaîne. */
    Mono<String> tete();

    /** Page filtrée, les plus récentes d'abord. */
    Mono<Page<EntreeJournalAudit>> rechercher(FiltreAudit filtre, Pagination pagination);
}
