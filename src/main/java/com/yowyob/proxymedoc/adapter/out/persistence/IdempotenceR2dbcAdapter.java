package com.yowyob.proxymedoc.adapter.out.persistence;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.IdempotencePort;
import reactor.core.publisher.Mono;

/** AUD-04 : table idempotence (migration 015). */
@Component
class IdempotenceR2dbcAdapter implements IdempotencePort {

    private final DatabaseClient db;

    IdempotenceR2dbcAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Boolean> reserver(long utilisateurId, String cle, String methode, String chemin) {
        return db.sql("""
                        INSERT INTO idempotence (utilisateur_id, cle, methode, chemin, statut)
                        VALUES (:utilisateur, :cle, :methode, :chemin, 'EN_COURS')
                        ON CONFLICT (utilisateur_id, cle) DO NOTHING
                        """)
                .bind("utilisateur", utilisateurId)
                .bind("cle", cle)
                .bind("methode", methode)
                .bind("chemin", chemin)
                .fetch().rowsUpdated()
                .map(n -> n == 1);
    }

    @Override
    public Mono<ReponseMemorisee> lire(long utilisateurId, String cle) {
        return db.sql("""
                        SELECT methode, chemin, statut, code_http, type_contenu, corps
                          FROM idempotence WHERE utilisateur_id = :utilisateur AND cle = :cle
                        """)
                .bind("utilisateur", utilisateurId)
                .bind("cle", cle)
                .map(row -> {
                    ByteBuffer corps = row.get("corps", ByteBuffer.class);
                    byte[] octets = null;
                    if (corps != null) {
                        octets = new byte[corps.remaining()];
                        corps.get(octets);
                    }
                    return new ReponseMemorisee(row.get("methode", String.class), row.get("chemin", String.class),
                            "EN_COURS".equals(row.get("statut", String.class)), row.get("code_http", Integer.class),
                            row.get("type_contenu", String.class), octets);
                })
                .one();
    }

    @Override
    public Mono<Void> terminer(long utilisateurId, String cle, int codeHttp, String typeContenu, byte[] corps) {
        DatabaseClient.GenericExecuteSpec requete = db.sql("""
                        UPDATE idempotence
                           SET statut = 'TERMINEE', code_http = :code, type_contenu = :type, corps = :corps
                         WHERE utilisateur_id = :utilisateur AND cle = :cle
                        """)
                .bind("code", codeHttp)
                .bind("corps", ByteBuffer.wrap(corps))
                .bind("utilisateur", utilisateurId)
                .bind("cle", cle);
        requete = typeContenu == null ? requete.bindNull("type", String.class) : requete.bind("type", typeContenu);
        return requete.then();
    }

    @Override
    public Mono<Void> oublier(long utilisateurId, String cle) {
        return db.sql("DELETE FROM idempotence WHERE utilisateur_id = :utilisateur AND cle = :cle")
                .bind("utilisateur", utilisateurId)
                .bind("cle", cle)
                .then();
    }

    @Override
    public Mono<Long> purger(Instant avant, Instant enCoursAvant) {
        return db.sql("""
                        DELETE FROM idempotence
                         WHERE cree_le < :avant OR (statut = 'EN_COURS' AND cree_le < :enCoursAvant)
                        """)
                .bind("avant", OffsetDateTime.ofInstant(avant, ZoneOffset.UTC))
                .bind("enCoursAvant", OffsetDateTime.ofInstant(enCoursAvant, ZoneOffset.UTC))
                .fetch().rowsUpdated();
    }
}
