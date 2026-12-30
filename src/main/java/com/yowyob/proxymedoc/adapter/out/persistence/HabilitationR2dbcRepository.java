package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Statuts et types passés en texte : la conversion automatique vers l'énumération ne sait pas les encoder. */
interface HabilitationR2dbcRepository extends ReactiveCrudRepository<HabilitationEntity, Long> {

    @Query("SELECT * FROM habilitation WHERE utilisateur_id = :utilisateurId ORDER BY date_demande DESC, id DESC")
    Flux<HabilitationEntity> parUtilisateur(Long utilisateurId);

    @Query("""
            SELECT * FROM habilitation
             WHERE utilisateur_id = :utilisateurId AND type = :type AND statut IN ('DEMANDEE', 'VALIDEE', 'SUSPENDUE')
            """)
    Mono<HabilitationEntity> enCours(Long utilisateurId, String type);

    /** Statut réel : une habilitation validée ou suspendue dont la date est passée compte comme EXPIREE. */
    String STATUT_EFFECTIF =
            "(CASE WHEN statut IN ('VALIDEE', 'SUSPENDUE') AND date_expiration < :jour THEN 'EXPIREE' ELSE statut END)";

    @Query("SELECT * FROM habilitation WHERE " + STATUT_EFFECTIF + " = :statut ORDER BY date_demande, id LIMIT :limite OFFSET :decalage")
    Flux<HabilitationEntity> pageParStatut(String statut, LocalDate jour, int limite, long decalage);

    @Query("SELECT * FROM habilitation ORDER BY date_demande DESC, id DESC LIMIT :limite OFFSET :decalage")
    Flux<HabilitationEntity> page(int limite, long decalage);

    @Query("SELECT COUNT(*) FROM habilitation WHERE " + STATUT_EFFECTIF + " = :statut")
    Mono<Long> compterParStatut(String statut, LocalDate jour);

    // TEC-02 : mêmes pages dans l'ordre inverse (?tri=date ou -date).
    @Query("SELECT * FROM habilitation WHERE " + STATUT_EFFECTIF + " = :statut ORDER BY date_demande DESC, id DESC LIMIT :limite OFFSET :decalage")
    Flux<HabilitationEntity> pageParStatutInverse(String statut, LocalDate jour, int limite, long decalage);

    @Query("SELECT * FROM habilitation ORDER BY date_demande, id LIMIT :limite OFFSET :decalage")
    Flux<HabilitationEntity> pageInverse(int limite, long decalage);
}
