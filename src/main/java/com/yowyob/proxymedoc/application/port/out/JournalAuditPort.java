package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAuditEnregistre;
import reactor.core.publisher.Mono;

/** Port d'ajout atomique au journal d'audit. */
public interface JournalAuditPort {

    Mono<EvenementAuditEnregistre> enregistrer(EvenementAudit evenement);
}
