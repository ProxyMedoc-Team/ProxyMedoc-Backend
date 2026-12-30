package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAuditEnregistre;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import reactor.core.publisher.Mono;

/** Port d'ajout atomique au journal d'audit. */
public interface JournalAuditPort {

    Mono<EvenementAuditEnregistre> enregistrer(EvenementAudit evenement);

    default Mono<Page<EvenementAudit>> consulter(CriteresAudit criteres, Pagination pagination) {
        return Mono.error(new UnsupportedOperationException("La consultation du journal n'est pas prise en charge"));
    }

    default Mono<VerificationAudit> verifierIntegrite() {
        return Mono.error(new UnsupportedOperationException("La vérification du journal n'est pas prise en charge"));
    }
}
