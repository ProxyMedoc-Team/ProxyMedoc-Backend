package com.yowyob.proxymedoc.application.service;

import java.util.List;
import java.util.Map;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** RES-07 et REG-02 : suivi des réservations et consultation des reçus. */
@Service
public class SuiviReservationService {

    private final DatabaseClient db;

    public SuiviReservationService(DatabaseClient db) {
        this.db = db;
    }

    /** Réservée au patient et à l'officine concernée ; sinon introuvable. */
    public Mono<Map<String, Object>> detail(Long id, Utilisateur u) {
        return lire("SELECT id, statut, version, date_reservation, date_expiration, date_retrait, expire_le, motif_refus, "
                        + "code_retrait FROM reservation WHERE id = :id AND " + filtre(u), u)
                .bind("id", id)
                .fetch().one()
                .switchIfEmpty(Mono.error(new IntrouvableException("Réservation introuvable")))
                .flatMap(r -> Mono.zip(
                                liste("SELECT medicament_id, quantite, quantite_delivree, prix_unitaire, unite_vente "
                                        + "FROM reservation_ligne WHERE reservation_id = :id ORDER BY id", id),
                                liste("SELECT ancien_statut, nouveau_statut, motif, cree_le "
                                        + "FROM reservation_historique WHERE reservation_id = :id ORDER BY id", id))
                        .map(t -> {
                            // Le code de retrait n'est montré qu'au patient.
                            if (!u.estPatient()) {
                                r.remove("code_retrait");
                            }
                            r.put("lignes", t.getT1());
                            r.put("historique", t.getT2());
                            return r;
                        }));
    }

    /** RES-07 : liste paginée avec tous les médicaments. L'administrateur voit tout. */
    public Mono<Map<String, Object>> liste(Utilisateur u, String statut, int page, int taille) {
        int p = Math.max(page, 0);
        int t = Math.min(Math.max(taille, 1), 100);
        boolean admin = "ADMIN".equalsIgnoreCase(String.valueOf(u.getRole()));
        String conditions = (admin ? "1 = 1" : filtre(u))
                + (statut == null || statut.isBlank() ? "" : " AND statut = :statut");

        DatabaseClient.GenericExecuteSpec selection = db.sql("SELECT id, statut, version, date_reservation, "
                + "date_expiration, date_retrait FROM reservation WHERE " + conditions
                + " ORDER BY id DESC LIMIT " + t + " OFFSET " + (long) p * t);
        DatabaseClient.GenericExecuteSpec comptage = db.sql("SELECT COUNT(*) AS total FROM reservation WHERE "
                + conditions);
        if (!admin) {
            Long acteur = u.estPatient() || u.getPharmacieId() == null ? u.getId() : u.getPharmacieId();
            selection = selection.bind("acteur", acteur);
            comptage = comptage.bind("acteur", acteur);
        }
        if (statut != null && !statut.isBlank()) {
            selection = selection.bind("statut", statut.trim().toUpperCase());
            comptage = comptage.bind("statut", statut.trim().toUpperCase());
        }
        Mono<List<Map<String, Object>>> contenu = selection.fetch().all()
                .concatMap(r -> liste("SELECT l.medicament_id, m.denomination, l.quantite, l.quantite_delivree "
                        + "FROM reservation_ligne l JOIN medicament m ON m.id = l.medicament_id "
                        + "WHERE l.reservation_id = :id ORDER BY l.id", ((Number) r.get("id")).longValue())
                        .map(lignes -> {
                            r.put("lignes", lignes);
                            return r;
                        }))
                .collectList();
        Mono<Long> total = comptage.map((row, meta) -> row.get("total", Long.class)).one();
        return Mono.zip(contenu, total).map(z -> Map.<String, Object>of(
                "contenu", z.getT1(), "page", p, "taille", t, "total", z.getT2()));
    }

    public Mono<Map<String, Object>> recus(Utilisateur u, int page, int taille) {
        int p = Math.max(page, 0);
        int t = Math.min(Math.max(taille, 1), 100);
        Mono<List<Map<String, Object>>> contenu = lire("SELECT id, numero, reservation_id, pharmacie_nom, montant, "
                + "mode_reglement, emis_le, annule_le FROM recu WHERE " + filtre(u)
                + " ORDER BY id DESC LIMIT " + t + " OFFSET " + (long) p * t, u)
                .fetch().all().collectList();
        Mono<Long> total = lire("SELECT COUNT(*) AS total FROM recu WHERE " + filtre(u), u)
                .map((row, meta) -> row.get("total", Long.class))
                .one();
        return Mono.zip(contenu, total).map(z -> Map.<String, Object>of(
                "contenu", z.getT1(), "page", p, "taille", t, "total", z.getT2()));
    }

    public Mono<Map<String, Object>> recu(Long id, Utilisateur u) {
        return lire("SELECT * FROM recu WHERE id = :id AND " + filtre(u), u)
                .bind("id", id)
                .fetch().one()
                .switchIfEmpty(Mono.error(new IntrouvableException("Reçu introuvable")))
                .flatMap(r -> liste("SELECT produit, unite_vente, quantite, prix_unitaire FROM recu_ligne "
                        + "WHERE recu_id = :id ORDER BY id", id)
                        .map(lignes -> {
                            r.put("lignes", lignes);
                            return r;
                        }));
    }

    /** Patient : les siens ; officine : les siens ; les autres : rien. */
    private static String filtre(Utilisateur u) {
        if (u.estPatient()) {
            return "patient_id = :acteur";
        }
        return u.gere(u.getPharmacieId()) ? "pharmacie_id = :acteur" : "1 = 0 AND :acteur IS NOT NULL";
    }

    private DatabaseClient.GenericExecuteSpec lire(String sql, Utilisateur u) {
        Long acteur = u.estPatient() || u.getPharmacieId() == null ? u.getId() : u.getPharmacieId();
        return db.sql(sql).bind("acteur", acteur);
    }

    private Mono<List<Map<String, Object>>> liste(String sql, Long id) {
        return db.sql(sql).bind("id", id).fetch().all().collectList();
    }
}
