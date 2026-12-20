package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Habilitation;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface HabilitationRepositoryPort {

    Mono<Habilitation> findById(Long id);

    Mono<Habilitation> save(Habilitation habilitation);

    /** Les plus récentes d'abord. */
    Flux<Habilitation> parUtilisateur(Long utilisateurId);

    /** Demande DEMANDEE, VALIDEE ou SUSPENDUE de ce type (au plus une), même expirée. */
    Mono<Habilitation> enCours(Long utilisateurId, TypeHabilitation type);

    /**
     * Par statut réel à la date {@code jour} (une validée dont la date est passée est EXPIREE) ;
     * statut null = toutes (les plus récentes d'abord) ; sinon les plus anciennes d'abord (file d'attente).
     */
    Mono<Page<Habilitation>> parStatut(StatutHabilitation statut, LocalDate jour, Pagination pagination);

    /**
     * Change le statut seulement s'il vaut encore {@code attendu} : de deux décisions simultanées,
     * une seule gagne. {@code dateExpiration} null = inchangée.
     */
    Mono<Boolean> changerStatut(Long id, StatutHabilitation attendu, StatutHabilitation nouveau, String motif,
                                LocalDate dateExpiration, Long auteurId, LocalDateTime date);
}
