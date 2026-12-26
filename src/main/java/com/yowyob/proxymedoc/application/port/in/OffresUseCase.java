package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeMouvement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Bloc 2 — offres d'une officine (STK-01 à STK-05). Catalogue propre à chaque officine : une offre
 * est un médicament de son catalogue avec son prix et son stock ; l'identifiant d'une offre est
 * celui du médicament.
 */
public interface OffresUseCase {

    record OffreDetaillee(Medicament medicament, Stock stock) {
    }

    /** null = inchangé. Prix en XAF entiers, par unité de vente (boîte, flacon…). */
    record ModificationOffre(Long prix, Boolean publiee, Boolean delivrable, Integer seuilAlerte, String uniteVente) {
    }

    record NouvelleOffre(Medicament fiche, Long prix, Integer quantiteInitiale, Integer seuilAlerte, Boolean publiee,
                         Boolean delivrable, String uniteVente) {
    }

    /** alerte = null, « STOCK_FAIBLE » ou « RUPTURE » si ce mouvement a déclenché une alerte (STK-03). */
    record ResultatMouvement(MouvementStock mouvement, OffreDetaillee offre, String alerte) {
    }

    /** etat : actives (défaut), inactives, toutes. sousSeuil : seulement les offres à réapprovisionner. */
    Mono<Page<OffreDetaillee>> mesOffres(Utilisateur pharmacien, String q, String etat, Boolean sousSeuil,
                                         Pagination pagination);

    Mono<OffreDetaillee> monOffre(Utilisateur pharmacien, Long medicamentId);

    Mono<OffreDetaillee> creer(Utilisateur pharmacien, NouvelleOffre offre);

    Mono<OffreDetaillee> modifier(Utilisateur pharmacien, Long medicamentId, ModificationOffre modification);

    /** STK-05 : l'offre disparaît du public ; réservations, reçus et mouvements restent. */
    Mono<OffreDetaillee> desactiver(Utilisateur pharmacien, Long medicamentId);

    Mono<OffreDetaillee> reactiver(Utilisateur pharmacien, Long medicamentId);

    /** STK-02. 409 si le physique deviendrait inférieur au stock bloqué par des réservations. */
    Mono<ResultatMouvement> mouvement(Utilisateur pharmacien, Long medicamentId, TypeMouvement type, Integer quantite,
                                      String motif);

    Mono<Page<MouvementStock>> mouvements(Utilisateur pharmacien, Long medicamentId, Pagination pagination);

    /** STK-03 : offres actives sous le seuil ou en rupture. */
    Mono<List<OffreDetaillee>> alertes(Utilisateur pharmacien);

    /** STK-04 : offres visibles d'une officine validée (404 sinon), sans quantité exacte. */
    Mono<List<OffreDetaillee>> offresPubliques(Long pharmacieId);
}
