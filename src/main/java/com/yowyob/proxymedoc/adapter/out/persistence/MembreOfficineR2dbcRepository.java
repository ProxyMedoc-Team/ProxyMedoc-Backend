package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

interface MembreOfficineR2dbcRepository extends ReactiveCrudRepository<MembreOfficineEntity, Long> {

    @Query("""
            SELECT * FROM membre_officine
             WHERE pharmacie_id = :pharmacieId AND statut IN ('INVITE', 'ACTIF')
             ORDER BY date_invitation, id
            """)
    Flux<MembreOfficineEntity> enCoursDe(Long pharmacieId);

    @Query("SELECT * FROM membre_officine WHERE pharmacie_id = :pharmacieId AND email = :email AND statut IN ('INVITE', 'ACTIF')")
    Mono<MembreOfficineEntity> enCours(Long pharmacieId, String email);

    @Query("SELECT * FROM membre_officine WHERE utilisateur_id = :utilisateurId AND statut = 'ACTIF' ORDER BY date_reponse, id")
    Flux<MembreOfficineEntity> actifsDe(Long utilisateurId);

    @Query("SELECT * FROM membre_officine WHERE utilisateur_id = :utilisateurId AND pharmacie_id = :pharmacieId AND statut = 'ACTIF'")
    Mono<MembreOfficineEntity> actif(Long utilisateurId, Long pharmacieId);

    @Query("""
            SELECT * FROM membre_officine
             WHERE statut = 'INVITE' AND (utilisateur_id = :utilisateurId OR email = :email)
             ORDER BY date_invitation DESC, id DESC
            """)
    Flux<MembreOfficineEntity> invitationsPour(Long utilisateurId, String email);

    @Query("SELECT utilisateur_id FROM membre_officine WHERE pharmacie_id = :pharmacieId AND statut = 'ACTIF'")
    Flux<Long> utilisateursActifs(Long pharmacieId);
}
