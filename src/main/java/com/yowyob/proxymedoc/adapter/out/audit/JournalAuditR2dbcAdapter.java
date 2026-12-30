package com.yowyob.proxymedoc.adapter.out.audit;

import java.time.ZoneOffset;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.context.ContexteRequete;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.model.EmpreinteAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAuditEnregistre;
import reactor.core.publisher.Mono;

/** Ajout transactionnel à la chaîne d'audit PostgreSQL. */
@Component
class JournalAuditR2dbcAdapter implements JournalAuditPort {

    private static final String VERROUILLER_CHAINE = """
            SELECT derniere_empreinte
              FROM journal_audit_chaine
             WHERE singleton = TRUE
             FOR UPDATE
            """;

    private static final String INSERER = """
            INSERT INTO journal_audit (
                id, acteur_id, role, contexte_type, contexte_id, objet_type, objet_id,
                action, ancien_statut, nouveau_statut, date_utc, correlation_id, ip, application,
                empreinte_precedente, empreinte
            ) VALUES (
                :id, :acteurId, :role, :contexteType, :contexteId, :objetType, :objetId,
                :action, :ancienStatut, :nouveauStatut, :dateUtc, :correlationId, :ip, :application,
                :empreintePrecedente, :empreinte
            )
            """;

    static final String APPLICATION_SYSTEME = "proxymedoc-backend";

    private final DatabaseClient db;
    private final TransactionalOperator transactions;

    JournalAuditR2dbcAdapter(DatabaseClient db, TransactionalOperator transactions) {
        this.db = db;
        this.transactions = transactions;
    }

    @Override
    public Mono<EvenementAuditEnregistre> enregistrer(EvenementAudit evenement) {
        return transactions.transactional(Mono.deferContextual(context -> {
            // Champs de contexte (AUD-01) : ceux de la requête en cours ; une tâche planifiée n'a ni IP
            // ni application cliente, l'application est alors le backend lui-même.
            EvenementAudit complet = evenement.avecContexte(
                    context.getOrDefault(CorrelationId.CONTEXT_KEY, UUID.randomUUID().toString()),
                    context.getOrDefault(ContexteRequete.IP_KEY, null),
                    context.getOrDefault(ContexteRequete.APPLICATION_KEY, APPLICATION_SYSTEME));
            return db.sql(VERROUILLER_CHAINE)
                    .map((row, metadata) -> row.get("derniere_empreinte", String.class))
                    .one()
                    .switchIfEmpty(Mono.error(new IllegalStateException("La tête de la chaîne d'audit est absente")))
                    .flatMap(precedente -> inserer(complet, precedente));
        }));
    }

    private Mono<EvenementAuditEnregistre> inserer(EvenementAudit evenement, String precedente) {
        String empreinte = EmpreinteAudit.calculer(evenement, precedente);
        GenericExecuteSpec requete = db.sql(INSERER)
                .bind("id", evenement.id())
                .bind("acteurId", evenement.acteurId())
                .bind("role", evenement.role())
                .bind("objetType", evenement.objetType())
                .bind("objetId", evenement.objetId())
                .bind("action", evenement.action())
                .bind("dateUtc", OffsetDateTime.ofInstant(evenement.dateUtc(), ZoneOffset.UTC))
                .bind("correlationId", UUID.fromString(evenement.correlationId()))
                .bind("empreintePrecedente", precedente)
                .bind("empreinte", empreinte);
        requete = optionnel(requete, "contexteType", evenement.contexteType());
        requete = optionnel(requete, "contexteId", evenement.contexteId());
        requete = optionnel(requete, "ancienStatut", evenement.ancienStatut());
        requete = optionnel(requete, "nouveauStatut", evenement.nouveauStatut());
        requete = optionnel(requete, "ip", evenement.ip());
        requete = optionnel(requete, "application", evenement.application());

        EvenementAuditEnregistre enregistre = new EvenementAuditEnregistre(evenement, precedente, empreinte);
        return requete.then()
                .then(db.sql("""
                        UPDATE journal_audit_chaine
                           SET derniere_empreinte = :empreinte
                         WHERE singleton = TRUE AND derniere_empreinte = :precedente
                        """)
                        .bind("empreinte", empreinte)
                        .bind("precedente", precedente)
                        .fetch()
                        .rowsUpdated())
                .flatMap(lignes -> lignes == 1
                        ? Mono.just(enregistre)
                        : Mono.error(new IllegalStateException("La tête de la chaîne d'audit a changé")));
    }

    private static GenericExecuteSpec optionnel(GenericExecuteSpec requete, String cle, String valeur) {
        return valeur == null ? requete.bindNull(cle, String.class) : requete.bind(cle, valeur);
    }
}
