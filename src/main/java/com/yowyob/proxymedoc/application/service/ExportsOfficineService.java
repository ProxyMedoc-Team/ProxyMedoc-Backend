package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.ExportsOfficineUseCase;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.RecusPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.LigneRecu;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Csv;
import reactor.core.publisher.Mono;

/**
 * CNF-03 : l'officine est toujours celle du contexte actif du titulaire ; aucun paramètre ne permet
 * d'en viser une autre. Les reçus ne portent pas l'identité du patient (numéro de reçu seulement).
 */
@Service
public class ExportsOfficineService implements ExportsOfficineUseCase {

    static final List<String> ENTETE_STOCK = List.of("medicamentId", "denomination", "dosage", "forme", "physique",
            "bloque", "disponible", "seuilAlerte", "prixXaf", "publiee", "delivrable", "active", "majLe");
    static final List<String> ENTETE_RECUS = List.of("numero", "emisLe", "reservationId", "produit", "quantite",
            "prixUnitaireXaf", "montantXaf");

    private final StockRepositoryPort stocks;
    private final MedicamentRepositoryPort medicaments;
    private final RecusPort recus;

    public ExportsOfficineService(StockRepositoryPort stocks, MedicamentRepositoryPort medicaments, RecusPort recus) {
        this.stocks = stocks;
        this.medicaments = medicaments;
        this.recus = recus;
    }

    @Override
    public Mono<String> stockCsv(Utilisateur titulaire) {
        return ControleAcces.exigerTitulaire(titulaire, "exporter le stock")
                .flatMap(pharmacieId -> Mono.zip(
                        stocks.findByPharmacieId(pharmacieId).collectList(),
                        medicaments.findByPharmacieId(pharmacieId).collectMap(Medicament::getId, Function.identity())))
                .map(t -> Csv.document(ENTETE_STOCK, lignesStock(t.getT1(), t.getT2())));
    }

    static List<List<?>> lignesStock(List<Stock> liste, Map<Long, Medicament> parId) {
        return liste.stream()
                .filter(s -> parId.containsKey(s.getMedicamentId()))
                .sorted(Comparator.comparing((Stock s) -> nom(parId.get(s.getMedicamentId())),
                        String.CASE_INSENSITIVE_ORDER).thenComparing(Stock::getId))
                .<List<?>>map(s -> {
                    Medicament m = parId.get(s.getMedicamentId());
                    return java.util.Arrays.asList(m.getId(), m.getDenomination(), m.getDosage(), m.getFormeGalenique(),
                            s.physique(), s.bloque(), s.disponible(), s.seuil(), s.getPrixUnitaire(),
                            s.estPubliee(), s.estDelivrable(), s.estActive(), s.getMajLe());
                })
                .toList();
    }

    @Override
    public Mono<String> recusCsv(Utilisateur titulaire, LocalDate du, LocalDate au) {
        if (du != null && au != null && du.isAfter(au)) {
            return Mono.error(new IllegalArgumentException("La date de début est postérieure à la date de fin"));
        }
        return ControleAcces.exigerTitulaire(titulaire, "exporter les reçus")
                .flatMap(pharmacieId -> recus.deLOfficine(pharmacieId, du, au)
                        // Le port ne devrait rendre que les reçus de cette officine : on le vérifie.
                        .filter(r -> pharmacieId.equals(r.pharmacieId()))
                        .sort(Comparator.comparing(LigneRecu::emisLe, Comparator.nullsLast(Comparator.naturalOrder())))
                        .<List<?>>map(r -> java.util.Arrays.asList(r.numero(), r.emisLe(), r.reservationId(),
                                r.produit(), r.quantite(), r.prixUnitaire(), r.montant()))
                        .collectList())
                .map(lignes -> Csv.document(ENTETE_RECUS, lignes));
    }

    private static String nom(Medicament m) {
        return m.getDenomination() == null ? "" : m.getDenomination();
    }
}
