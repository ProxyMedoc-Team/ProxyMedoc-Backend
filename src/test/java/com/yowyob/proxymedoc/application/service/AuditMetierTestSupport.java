package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.domain.model.EvenementAuditEnregistre;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import java.util.ArrayList;
import java.util.List;
import reactor.core.publisher.Mono;

final class AuditMetierTestSupport {

    private AuditMetierTestSupport() {
    }

    static AuditMetier succes() {
        return capturer().audit();
    }

    static Capture capturer() {
        List<EvenementAudit> evenements = new ArrayList<>();
        AuditMetier audit = new AuditMetier(evenement -> {
            evenements.add(evenement);
            return Mono.just(new EvenementAuditEnregistre(evenement, "0".repeat(64), "0".repeat(64)));
        });
        return new Capture(audit, evenements);
    }

    record Capture(AuditMetier audit, List<EvenementAudit> evenements) {
    }
}
