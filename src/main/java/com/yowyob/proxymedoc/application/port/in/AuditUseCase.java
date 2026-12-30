package com.yowyob.proxymedoc.application.port.in;

import java.time.LocalDate;
import com.yowyob.proxymedoc.domain.model.EntreeJournalAudit;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import reactor.core.publisher.Mono;

/** Bloc 6 : contrôle (AUD-02) et consultation (AUD-03) du journal d'audit. */
public interface AuditUseCase {

    /** AUD-02 : recalcule toute la chaîne d'empreintes (admin). */
    Mono<VerificationAudit> verifier(Utilisateur admin);

    /**
     * AUD-03 : historique filtré selon le rôle. Admin : tout ; titulaire : son officine ; autres :
     * leurs propres actions.
     *
     * @param objet type d'objet (ex. RESERVATION) ou type et identifiant (ex. RESERVATION:42)
     */
    Mono<Page<EntreeJournalAudit>> historique(Utilisateur lecteur, String acteur, String objet, LocalDate du,
                                             LocalDate au, Pagination pagination);
}
