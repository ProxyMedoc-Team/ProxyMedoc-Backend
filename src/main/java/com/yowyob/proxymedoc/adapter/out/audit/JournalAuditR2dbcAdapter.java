package com.yowyob.proxymedoc.adapter.out.audit;

import java.time.ZoneOffset;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.Objects;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.DatabaseClient.GenericExecuteSpec;
import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.CriteresAudit;
import com.yowyob.proxymedoc.application.context.CorrelationId;
import com.yowyob.proxymedoc.application.port.out.JournalAuditPort;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.EmpreinteAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAudit;
import com.yowyob.proxymedoc.domain.model.EvenementAuditEnregistre;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import reactor.core.publisher.Mono;

/** Ajout transactionnel à la chaîne d'audit PostgreSQL. */
@Component
class JournalAuditR2dbcAdapter implements JournalAuditPort {

    private static final String VERROUILLER_CHAINE = """
            SELECT derniere_empreinte, derniere_sequence
              FROM journal_audit_chaine
             WHERE singleton = TRUE
             FOR UPDATE
            """;

    private static final String INSERER = """
            INSERT INTO journal_audit (
                sequence_id, id, acteur_id, role, contexte_type, contexte_id, objet_type, objet_id,
                action, ancien_statut, nouveau_statut, date_utc, correlation_id,
                empreinte_precedente, empreinte
            ) VALUES (
                :sequenceId, :id, :acteurId, :role, :contexteType, :contexteId, :objetType, :objetId,
                :action, :ancienStatut, :nouveauStatut, :dateUtc, :correlationId,
                :empreintePrecedente, :empreinte
            )
            """;

    private static final String LIRE_CHAINE = """
            SELECT j.sequence_id, j.id, j.acteur_id, j.role, j.contexte_type, j.contexte_id,
                   j.objet_type, j.objet_id, j.action, j.ancien_statut, j.nouveau_statut,
                   j.date_utc, j.correlation_id, j.empreinte_precedente, j.empreinte,
                   c.derniere_sequence, c.derniere_empreinte,
                   c.singleton IS NOT NULL AS tete_presente
              FROM (VALUES (TRUE)) AS ancre(singleton)
              LEFT JOIN journal_audit_chaine c ON c.singleton = ancre.singleton
              LEFT JOIN journal_audit j ON TRUE
             ORDER BY j.sequence_id
            """;

    private final DatabaseClient db;
    private final TransactionalOperator transactions;

    JournalAuditR2dbcAdapter(DatabaseClient db, TransactionalOperator transactions) {
        this.db = db;
        this.transactions = transactions;
    }

    @Override
    public Mono<EvenementAuditEnregistre> enregistrer(EvenementAudit evenement) {
        return transactions.transactional(Mono.deferContextual(context -> {
            String correlation = evenement.correlationId();
            if (correlation == null) {
                correlation = context.getOrDefault(CorrelationId.CONTEXT_KEY, UUID.randomUUID().toString());
            }
            EvenementAudit complet = evenement.avecCorrelationId(correlation)
                    .avecDateUtc(evenement.dateUtc().truncatedTo(ChronoUnit.MICROS));
            return db.sql(VERROUILLER_CHAINE)
                    .map((row, metadata) -> new TeteAudit(row.get("derniere_empreinte", String.class),
                            row.get("derniere_sequence", Long.class)))
                    .one()
                    .switchIfEmpty(Mono.error(new IllegalStateException("La tête de la chaîne d'audit est absente")))
                    .flatMap(tete -> inserer(complet, tete));
        }));
    }

    @Override
    public Mono<Page<EvenementAudit>> consulter(CriteresAudit criteres, Pagination pagination) {
        StringBuilder where = new StringBuilder(" WHERE TRUE");
        if (criteres.acteurId() != null) where.append(" AND acteur_id = :acteurId");
        if (criteres.objetId() != null) where.append(" AND objet_id = :objetId");
        if (criteres.contexteType() != null) where.append(" AND contexte_type = :contexteType");
        if (criteres.contexteId() != null) where.append(" AND contexte_id = :contexteId");
        if (criteres.du() != null) where.append(" AND date_utc >= :du");
        if (criteres.au() != null) where.append(" AND date_utc <= :au");

        var total = requete(criteres,
                "SELECT COUNT(*) AS total FROM journal_audit" + where)
                .map((row, metadata) -> row.get("total", Long.class))
                .one()
                .defaultIfEmpty(0L);
        String selection = """
                SELECT sequence_id, id, acteur_id, role, contexte_type, contexte_id,
                       objet_type, objet_id, action, ancien_statut, nouveau_statut,
                       date_utc, correlation_id
                  FROM journal_audit
                """ + where + " ORDER BY sequence_id DESC LIMIT :limite OFFSET :decalage";
        var contenu = requete(criteres, selection)
                .bind("limite", pagination.taille())
                .bind("decalage", pagination.decalage())
                .map((row, metadata) -> lire(row))
                .all()
                .collectList();
        return Mono.zip(contenu, total)
                .map(resultat -> new Page<>(resultat.getT1(), pagination.page(), pagination.taille(), resultat.getT2()));
    }

    @Override
    public Mono<VerificationAudit> verifierIntegrite() {
        return db.sql(LIRE_CHAINE)
                .filter((statement, next) -> next.execute(statement.fetchSize(500)))
                .map((row, metadata) -> new LigneVerification(
                        row.get("sequence_id", Long.class),
                        row.get("empreinte_precedente", String.class),
                        row.get("empreinte", String.class),
                        row.get("sequence_id", Long.class) == null ? null : evenement(row),
                        row.get("derniere_sequence", Long.class),
                        row.get("derniere_empreinte", String.class),
                        Boolean.TRUE.equals(row.get("tete_presente", Boolean.class))))
                .all()
                .reduce(new EtatVerification(), EtatVerification::ajouter)
                .map(EtatVerification::resultat);
    }

    private GenericExecuteSpec requete(CriteresAudit criteres, String sql) {
        GenericExecuteSpec spec = db.sql(sql);
        if (criteres.acteurId() != null) spec = spec.bind("acteurId", criteres.acteurId());
        if (criteres.objetId() != null) spec = spec.bind("objetId", criteres.objetId());
        if (criteres.contexteType() != null) spec = spec.bind("contexteType", criteres.contexteType());
        if (criteres.contexteId() != null) spec = spec.bind("contexteId", criteres.contexteId());
        if (criteres.du() != null) spec = spec.bind("du", criteres.du().atOffset(ZoneOffset.UTC));
        if (criteres.au() != null) spec = spec.bind("au", criteres.au().atOffset(ZoneOffset.UTC));
        return spec;
    }

    private Mono<EvenementAuditEnregistre> inserer(EvenementAudit evenement, TeteAudit tete) {
        long sequence = tete.sequence() + 1;
        String empreinte = EmpreinteAudit.calculer(evenement, tete.empreinte());
        GenericExecuteSpec requete = db.sql(INSERER)
                .bind("sequenceId", sequence)
                .bind("id", evenement.id())
                .bind("acteurId", evenement.acteurId())
                .bind("role", evenement.role())
                .bind("objetType", evenement.objetType())
                .bind("objetId", evenement.objetId())
                .bind("action", evenement.action())
                .bind("dateUtc", OffsetDateTime.ofInstant(evenement.dateUtc(), ZoneOffset.UTC))
                .bind("correlationId", UUID.fromString(evenement.correlationId()))
                .bind("empreintePrecedente", tete.empreinte())
                .bind("empreinte", empreinte);
        requete = optionnel(requete, "contexteType", evenement.contexteType());
        requete = optionnel(requete, "contexteId", evenement.contexteId());
        requete = optionnel(requete, "ancienStatut", evenement.ancienStatut());
        requete = optionnel(requete, "nouveauStatut", evenement.nouveauStatut());

        EvenementAuditEnregistre enregistre = new EvenementAuditEnregistre(evenement, tete.empreinte(), empreinte);
        return requete.then()
                .then(db.sql("""
                        UPDATE journal_audit_chaine
                           SET derniere_empreinte = :empreinte, derniere_sequence = :sequence
                         WHERE singleton = TRUE AND derniere_empreinte = :precedente
                           AND derniere_sequence = :sequencePrecedente
                        """)
                        .bind("empreinte", empreinte)
                        .bind("sequence", sequence)
                        .bind("precedente", tete.empreinte())
                        .bind("sequencePrecedente", tete.sequence())
                        .fetch()
                        .rowsUpdated())
                .flatMap(lignes -> lignes == 1
                        ? Mono.just(enregistre)
                        : Mono.error(new IllegalStateException("La tête de la chaîne d'audit a changé")));
    }

    private static GenericExecuteSpec optionnel(GenericExecuteSpec requete, String cle, String valeur) {
        return valeur == null ? requete.bindNull(cle, String.class) : requete.bind(cle, valeur);
    }

    private static EvenementAudit lire(io.r2dbc.spi.Readable row) {
        return evenement(row);
    }

    private static EvenementAudit evenement(io.r2dbc.spi.Readable row) {
        return new EvenementAudit(row.get("id", UUID.class),
                row.get("acteur_id", String.class), row.get("role", String.class),
                row.get("contexte_type", String.class), row.get("contexte_id", String.class),
                row.get("objet_type", String.class), row.get("objet_id", String.class),
                row.get("action", String.class), row.get("ancien_statut", String.class),
                row.get("nouveau_statut", String.class),
                row.get("date_utc", OffsetDateTime.class).toInstant(),
                row.get("correlation_id", UUID.class).toString());
    }

    private record TeteAudit(String empreinte, long sequence) {
    }

    private record LigneVerification(Long sequence, String precedente, String empreinte,
                                     EvenementAudit evenement, Long derniereSequence,
                                     String derniereEmpreinte, boolean tetePresente) {
    }

    private static final class EtatVerification {
        private long nombre;
        private long prochaineSequence = 1;
        private String empreinteAttendue = "0".repeat(64);
        private String anomalie;
        private Long sequenceAnomalie;
        private Long derniereSequence;
        private String derniereEmpreinte;
        private boolean tetePresente;

        EtatVerification ajouter(LigneVerification ligne) {
            derniereSequence = ligne.derniereSequence();
            derniereEmpreinte = ligne.derniereEmpreinte();
            tetePresente = ligne.tetePresente();
            if (ligne.sequence() == null) return this;

            nombre++;
            if (anomalie == null && ligne.sequence() != prochaineSequence) {
                anomalie("SEQUENCE_MANQUANTE", prochaineSequence);
            } else if (anomalie == null && !Objects.equals(ligne.precedente(), empreinteAttendue)) {
                anomalie("LIEN_INVALIDE", ligne.sequence());
            } else if (anomalie == null
                    && !Objects.equals(EmpreinteAudit.calculer(ligne.evenement(), ligne.precedente()), ligne.empreinte())) {
                anomalie("EMPREINTE_MODIFIEE", ligne.sequence());
            }
            prochaineSequence = ligne.sequence() + 1;
            empreinteAttendue = ligne.empreinte();
            return this;
        }

        private void anomalie(String code, Long sequence) {
            anomalie = code;
            sequenceAnomalie = sequence;
        }

        VerificationAudit resultat() {
            if (anomalie == null && !tetePresente) anomalie("TETE_ABSENTE", null);
            if (anomalie == null && derniereSequence != nombre) anomalie("SEQUENCE_MANQUANTE", nombre + 1);
            if (anomalie == null && !Objects.equals(derniereEmpreinte, empreinteAttendue)) {
                anomalie("TETE_INVALIDE", derniereSequence);
            }
            return new VerificationAudit(anomalie == null, nombre, anomalie, sequenceAnomalie);
        }
    }
}
