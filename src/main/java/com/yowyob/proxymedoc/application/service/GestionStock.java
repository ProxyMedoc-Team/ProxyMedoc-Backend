package com.yowyob.proxymedoc.application.service;

import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.MouvementStockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort.EtatMouvement;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockAlerte;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockRevenu;
import reactor.core.publisher.Mono;

/**
 * STK-02 / STK-03 : le seul chemin qui modifie le stock physique. Applique le mouvement en base
 * (écriture conditionnelle sous verrou), l'historise, puis publie (NOT-01) {@code StockAlerte} si
 * le disponible vient de passer sous le seuil ou à zéro, et {@code StockRevenu} s'il repasse de zéro
 * à au moins un (alertes « de nouveau disponible », NOT-04). À appeler dans une transaction.
 */
@Component
public class GestionStock {

    public static final String ALERTE_FAIBLE = "STOCK_FAIBLE";
    public static final String ALERTE_RUPTURE = "RUPTURE";

    public record Applique(MouvementStock mouvement, Stock stock, String alerte) {
    }

    private final StockRepositoryPort stocks;
    private final MouvementStockRepositoryPort mouvements;
    private final EvenementsPort evenements;
    private final AuditMetier audit;

    public GestionStock(StockRepositoryPort stocks, MouvementStockRepositoryPort mouvements,
                        EvenementsPort evenements, AuditMetier audit) {
        this.stocks = stocks;
        this.mouvements = mouvements;
        this.evenements = evenements;
        this.audit = audit;
    }

    /**
     * Applique un mouvement et l'audite (AUD-01) dans la transaction de l'appelant.
     *
     * @param auteur utilisateur à l'origine du mouvement ; {@code null} pour une écriture du système
     *               (données de démonstration), auditée sous l'acteur système
     */
    public Mono<Applique> appliquer(Stock stock, Medicament medicament, MouvementStock.Demande demande, Utilisateur auteur) {
        Long auteurId = auteur == null ? null : auteur.getId();
        return stocks.appliquerMouvement(stock.getId(), demande.delta(), demande.cible())
                .switchIfEmpty(Mono.error(() -> new TransitionInterditeException(
                        "Mouvement refusé : le stock physique ne peut pas descendre sous le stock réservé ("
                                + stock.bloque() + ") ni sous zéro")))
                .flatMap(etat -> mouvements.save(MouvementStock.applique(stock, demande, etat.physiqueAvant(),
                                etat.physiqueApres(), auteurId))
                        .flatMap(m -> audit.enregistrer(auteur, "OFFICINE", stock.getPharmacieId(), "MOUVEMENT_STOCK",
                                        m.getId(), "STOCK_MOUVEMENT_APPLIQUE", null, m.getType().name())
                                .then(stocks.findById(stock.getId()).flatMap(relu -> {
                                    String alerte = alerte(relu, etat);
                                    Mono<Void> seuil = alerte == null ? Mono.empty()
                                            : evenements.publier(new StockAlerte(relu.getPharmacieId(), relu.getId(),
                                                    ALERTE_RUPTURE.equals(alerte), etat.disponibleApres(), etat.seuil()));
                                    Mono<Void> retour = !revenu(relu, etat) ? Mono.empty()
                                            : evenements.publier(new StockRevenu(relu.getPharmacieId(), relu.getId(),
                                                    relu.getMedicamentId()));
                                    return seuil.then(retour).thenReturn(new Applique(m, relu, alerte));
                                }))));
    }

    /** Une seule alerte par franchissement ; rien pour une offre désactivée. */
    static String alerte(Stock stock, EtatMouvement etat) {
        if (!stock.estActive()) {
            return null;
        }
        if (etat.disponibleAvant() > 0 && etat.disponibleApres() == 0) {
            return ALERTE_RUPTURE;
        }
        if (Stock.seuilFranchi(etat.disponibleAvant(), etat.disponibleApres(), etat.seuil())) {
            return ALERTE_FAIBLE;
        }
        return null;
    }

    /** NOT-04 : le produit redevient disponible pour le public (offre active, publiée, délivrable). */
    static boolean revenu(Stock stock, EtatMouvement etat) {
        return stock.estActive() && stock.estPubliee() && stock.estDelivrable()
                && etat.disponibleAvant() == 0 && etat.disponibleApres() > 0;
    }
}
