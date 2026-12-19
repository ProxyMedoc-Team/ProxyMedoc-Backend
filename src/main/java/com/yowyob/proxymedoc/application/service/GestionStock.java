package com.yowyob.proxymedoc.application.service;

import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.MouvementStockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort.EtatMouvement;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import reactor.core.publisher.Mono;

/**
 * STK-02 / STK-03 : le seul chemin qui modifie le stock physique. Applique le mouvement en base
 * (écriture conditionnelle sous verrou), l'historise, puis prévient l'officine si le disponible
 * vient de passer sous le seuil ou à zéro. À appeler dans une transaction.
 */
@Component
public class GestionStock {

    public static final String ALERTE_FAIBLE = "STOCK_FAIBLE";
    public static final String ALERTE_RUPTURE = "RUPTURE";

    public record Applique(MouvementStock mouvement, Stock stock, String alerte) {
    }

    private final StockRepositoryPort stocks;
    private final MouvementStockRepositoryPort mouvements;
    private final Notificateur notificateur;

    public GestionStock(StockRepositoryPort stocks, MouvementStockRepositoryPort mouvements, Notificateur notificateur) {
        this.stocks = stocks;
        this.mouvements = mouvements;
        this.notificateur = notificateur;
    }

    public Mono<Applique> appliquer(Stock stock, Medicament medicament, MouvementStock.Demande demande, Long auteurId) {
        return stocks.appliquerMouvement(stock.getId(), demande.delta(), demande.cible())
                .switchIfEmpty(Mono.error(() -> new TransitionInterditeException(
                        "Mouvement refusé : le stock physique ne peut pas descendre sous le stock réservé ("
                                + stock.bloque() + ") ni sous zéro")))
                .flatMap(etat -> mouvements.save(MouvementStock.applique(stock, demande, etat.physiqueAvant(),
                                etat.physiqueApres(), auteurId))
                        .flatMap(m -> stocks.findById(stock.getId())
                                .flatMap(relu -> {
                                    String alerte = alerte(relu, etat);
                                    Mono<Void> envoi = alerte == null ? Mono.empty()
                                            : notificateur.notifierPharmacie(relu.getPharmacieId(),
                                                    TypeNotification.RUPTURE_STOCK, message(alerte, medicament, etat));
                                    return envoi.thenReturn(new Applique(m, relu, alerte));
                                })));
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

    private static String message(String alerte, Medicament medicament, EtatMouvement etat) {
        String nom = medicament != null && medicament.getDenomination() != null ? medicament.getDenomination() : "un produit";
        return ALERTE_RUPTURE.equals(alerte)
                ? "Rupture de stock : " + nom + " n'est plus disponible"
                : "Stock bas : " + nom + " (" + etat.disponibleApres() + " disponible(s), seuil " + etat.seuil() + ")";
    }
}
