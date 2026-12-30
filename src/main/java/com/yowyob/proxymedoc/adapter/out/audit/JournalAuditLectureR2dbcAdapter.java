package com.yowyob.proxymedoc.adapter.out.audit;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.JournalAuditLecturePort;
import com.yowyob.proxymedoc.domain.model.EntreeJournalAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.FiltreAudit;
import com.yowyob.proxymedoc.domain.model.Pagination;
import io.r2dbc.spi.Readable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Lecture du journal d'audit PostgreSQL : chaîne complète (AUD-02) et recherche paginée (AUD-03). */
@Component
class JournalAuditLectureR2dbcAdapter implements JournalAuditLecturePort {

    private static final String COLONNES = """
            rang, id, acteur_id, role, contexte_type, contexte_id, objet_type, objet_id, action,
            ancien_statut, nouveau_statut, date_utc, correlation_id, ip, application,
            empreinte_precedente, empreinte
            """;

    private final DatabaseClient db;

    JournalAuditLectureR2dbcAdapter(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Flux<EntreeJournalAudit> chaine() {
        return db.sql("SELECT " + COLONNES + " FROM journal_audit ORDER BY rang").map(JournalAuditLectureR2dbcAdapter::entree).all();
    }

    @Override
    public Mono<String> tete() {
        return db.sql("SELECT derniere_empreinte FROM journal_audit_chaine WHERE singleton = TRUE")
                .map(row -> row.get("derniere_empreinte", String.class))
                .one();
    }

    @Override
    public Mono<Page<EntreeJournalAudit>> rechercher(FiltreAudit filtre, Pagination pagination) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> valeurs = new LinkedHashMap<>();
        ajouter(conditions, valeurs, "acteur_id = :acteur", "acteur", filtre.acteurId());
        ajouter(conditions, valeurs, "objet_type = :objetType", "objetType", filtre.objetType());
        ajouter(conditions, valeurs, "objet_id = :objetId", "objetId", filtre.objetId());
        ajouter(conditions, valeurs, "contexte_type = :contexteType", "contexteType", filtre.contexteType());
        ajouter(conditions, valeurs, "contexte_id = :contexteId", "contexteId", filtre.contexteId());
        ajouter(conditions, valeurs, "date_utc >= :du", "du",
                filtre.du() == null ? null : OffsetDateTime.ofInstant(filtre.du(), ZoneOffset.UTC));
        ajouter(conditions, valeurs, "date_utc < :au", "au",
                filtre.au() == null ? null : OffsetDateTime.ofInstant(filtre.au(), ZoneOffset.UTC));
        String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);

        GenericExecuteSpec page = lier(db.sql("SELECT " + COLONNES + " FROM journal_audit" + where
                + " ORDER BY rang " + (pagination.inverse(true) ? "ASC" : "DESC") + " LIMIT :limite OFFSET :decalage"), valeurs)
                .bind("limite", pagination.taille())
                .bind("decalage", pagination.decalage());
        GenericExecuteSpec total = lier(db.sql("SELECT COUNT(*) AS n FROM journal_audit" + where), valeurs);
        return Mono.zip(page.map(JournalAuditLectureR2dbcAdapter::entree).all().collectList(),
                        total.map(row -> row.get("n", Long.class)).one())
                .map(t -> new Page<>(t.getT1(), pagination.page(), pagination.taille(), t.getT2()));
    }

    private static void ajouter(List<String> conditions, Map<String, Object> valeurs, String condition, String cle,
                                Object valeur) {
        if (valeur != null) {
            conditions.add(condition);
            valeurs.put(cle, valeur);
        }
    }

    private static GenericExecuteSpec lier(GenericExecuteSpec requete, Map<String, Object> valeurs) {
        for (Map.Entry<String, Object> e : valeurs.entrySet()) {
            requete = requete.bind(e.getKey(), e.getValue());
        }
        return requete;
    }

    private static EntreeJournalAudit entree(Readable row) {
        EvenementAudit evenement = new EvenementAudit(
                row.get("id", UUID.class),
                row.get("acteur_id", String.class),
                row.get("role", String.class),
                row.get("contexte_type", String.class),
                row.get("contexte_id", String.class),
                row.get("objet_type", String.class),
                row.get("objet_id", String.class),
                row.get("action", String.class),
                row.get("ancien_statut", String.class),
                row.get("nouveau_statut", String.class),
                row.get("date_utc", OffsetDateTime.class).toInstant(),
                row.get("correlation_id", UUID.class).toString(),
                row.get("ip", String.class),
                row.get("application", String.class));
        return new EntreeJournalAudit(row.get("rang", Long.class), evenement,
                row.get("empreinte_precedente", String.class), row.get("empreinte", String.class));
    }
}
