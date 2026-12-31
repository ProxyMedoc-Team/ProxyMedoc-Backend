package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.RecuRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.RecusPort;
import com.yowyob.proxymedoc.domain.model.LigneRecu;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class RecuAdapter implements RecuRepositoryPort, RecusPort {

    private static final String SELECTION = """
            SELECT r.numero, r.emis_le, r.pharmacie_id, r.pharmacie_nom, r.patient_id, r.reservation_id,
                   l.produit, l.quantite, l.prix_unitaire
              FROM recu r JOIN recu_ligne l ON l.recu_id = r.id
             WHERE r.annule_le IS NULL
            """;

    private final DatabaseClient db;
    private final NumeroRecu numeros;

    RecuAdapter(DatabaseClient db, NumeroRecu numeros) {
        this.db = db;
        this.numeros = numeros;
    }

    @Override
    public Mono<String> emettre(Nouveau n) {
        long montant = n.lignes().stream().mapToLong(l -> (long) l.quantite() * l.prixUnitaire()).sum();
        return numeros.suivant(n.pharmacieId(), n.reglement().encaisseLe().getYear())
                .flatMap(numero -> {
                    DatabaseClient.GenericExecuteSpec sql = db.sql("""
                                    INSERT INTO recu (numero, reservation_id, pharmacie_id, pharmacie_nom, patient_id,
                                        code_ordonnance, montant, mode_reglement, reference, encaisse_par, emis_le)
                                    VALUES (:numero, :reservation, :pharmacie, :nom, :patient,
                                        :code, :montant, :mode, :reference, :encaisseur, :date)
                                    RETURNING id
                                    """)
                            .bind("numero", numero)
                            .bind("reservation", n.reservationId())
                            .bind("pharmacie", n.pharmacieId())
                            .bind("nom", n.pharmacieNom())
                            .bind("patient", n.patientId())
                            .bind("montant", montant)
                            .bind("mode", n.reglement().mode().name())
                            .bind("encaisseur", n.reglement().encaissePar())
                            .bind("date", n.reglement().encaisseLe());
                    sql = texte(sql, "code", n.codeOrdonnance());
                    sql = texte(sql, "reference", n.reglement().reference());
                    return sql.map((row, meta) -> row.get("id", Long.class)).one()
                            .flatMap(id -> Flux.fromIterable(n.lignes())
                                    .concatMap(l -> ligne(id, l))
                                    .then(Mono.just(numero)));
                });
    }

    @Override
    public Mono<Long> remplacer(Long recuId, Long pharmacieId, Long auteurId, String motif,
                                String modeReglement, String reference) {
        // L'annulation d'abord : un seul reçu actif par réservation, et un seul remplacement gagne.
        // Le nouveau reçu porte la date de la correction, la même que l'annulation de l'ancien.
        LocalDateTime maintenant = LocalDateTime.now();
        return db.sql("UPDATE recu SET annule_le = :date, motif_annulation = :motif "
                        + "WHERE id = :id AND pharmacie_id = :p AND annule_le IS NULL")
                .bind("date", maintenant)
                .bind("motif", motif)
                .bind("id", recuId)
                .bind("p", pharmacieId)
                .fetch().rowsUpdated()
                .filter(n -> n > 0)
                .flatMap(n -> numeros.suivant(pharmacieId, LocalDate.now().getYear()))
                .flatMap(numero -> {
                    DatabaseClient.GenericExecuteSpec sql = db.sql("""
                                    INSERT INTO recu (numero, reservation_id, pharmacie_id, pharmacie_nom, patient_id,
                                        code_ordonnance, montant, mode_reglement, reference, encaisse_par, emis_le,
                                        remplace_recu_id)
                                    SELECT :numero, reservation_id, pharmacie_id, pharmacie_nom, patient_id,
                                        code_ordonnance, montant, COALESCE(:mode, mode_reglement),
                                        COALESCE(:reference, reference), :auteur, :date, id
                                      FROM recu WHERE id = :ancien
                                    RETURNING id
                                    """)
                            .bind("numero", numero)
                            .bind("auteur", auteurId)
                            .bind("date", maintenant)
                            .bind("ancien", recuId);
                    sql = texte(sql, "mode", modeReglement);
                    sql = texte(sql, "reference", reference);
                    return sql.map((row, meta) -> row.get("id", Long.class)).one();
                })
                .flatMap(nouveau -> db.sql("INSERT INTO recu_ligne "
                                + "(recu_id, produit, quantite, prix_unitaire, unite_vente) "
                                + "SELECT :nouveau, produit, quantite, prix_unitaire, unite_vente "
                                + "FROM recu_ligne WHERE recu_id = :ancien ORDER BY id")
                        .bind("nouveau", nouveau)
                        .bind("ancien", recuId)
                        .then()
                        .thenReturn(nouveau));
    }

    private Mono<Void> ligne(Long recuId, Ligne l) {
        DatabaseClient.GenericExecuteSpec sql = db.sql("INSERT INTO recu_ligne "
                        + "(recu_id, produit, quantite, prix_unitaire, unite_vente) "
                        + "VALUES (:recu, :produit, :quantite, :prix, :unite)")
                .bind("recu", recuId)
                .bind("produit", l.produit())
                .bind("quantite", l.quantite())
                .bind("prix", l.prixUnitaire());
        return texte(sql, "unite", l.uniteVente()).then();
    }

    private static DatabaseClient.GenericExecuteSpec texte(DatabaseClient.GenericExecuteSpec sql,
                                                          String nom, String valeur) {
        return valeur == null ? sql.bindNull(nom, String.class) : sql.bind(nom, valeur);
    }

    @Override
    public Flux<LigneRecu> duPatient(Long patientId) {
        return lire(db.sql(SELECTION + " AND r.patient_id = :id ORDER BY r.id, l.id").bind("id", patientId));
    }

    @Override
    public Flux<LigneRecu> deLOfficine(Long pharmacieId, LocalDate du, LocalDate au) {
        String sql = SELECTION + " AND r.pharmacie_id = :id";
        if (du != null) {
            sql += " AND r.emis_le >= :du";
        }
        if (au != null) {
            sql += " AND r.emis_le < :au";
        }
        DatabaseClient.GenericExecuteSpec requete = db.sql(sql + " ORDER BY r.id, l.id").bind("id", pharmacieId);
        if (du != null) {
            requete = requete.bind("du", du.atStartOfDay());
        }
        if (au != null) {
            requete = requete.bind("au", au.plusDays(1).atStartOfDay());
        }
        return lire(requete);
    }

    private Flux<LigneRecu> lire(DatabaseClient.GenericExecuteSpec requete) {
        return requete.map((row, meta) -> {
            int quantite = row.get("quantite", Integer.class);
            long prix = row.get("prix_unitaire", Integer.class);
            return new LigneRecu(row.get("numero", String.class), row.get("emis_le", LocalDateTime.class),
                    row.get("pharmacie_id", Long.class), row.get("pharmacie_nom", String.class),
                    row.get("patient_id", Long.class), row.get("reservation_id", Long.class),
                    row.get("produit", String.class), quantite, prix, quantite * prix);
        }).all();
    }
}
