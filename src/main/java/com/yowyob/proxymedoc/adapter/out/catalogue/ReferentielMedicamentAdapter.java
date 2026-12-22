package com.yowyob.proxymedoc.adapter.out.catalogue;

import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReferentielPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.ProduitReference;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Mono;

/**
 * Produits prescriptibles, lus dans les catalogues des officines (il n'y a pas de référentiel
 * commun : chaque pharmacie a son propre catalogue). Un médicament n'est retenu que si son offre est
 * active (STK-05 : une offre désactivée ne se prescrit plus) et si son officine est validée
 * (PHA-02) ; sinon le produit est inconnu, comme s'il n'existait pas.
 */
@Component
class ReferentielMedicamentAdapter implements ReferentielPort {

    private final MedicamentRepositoryPort medicaments;
    private final StockRepositoryPort stocks;
    private final PharmacieRepositoryPort pharmacies;

    ReferentielMedicamentAdapter(MedicamentRepositoryPort medicaments, StockRepositoryPort stocks,
                                 PharmacieRepositoryPort pharmacies) {
        this.medicaments = medicaments;
        this.stocks = stocks;
        this.pharmacies = pharmacies;
    }

    @Override
    public Mono<ProduitReference> trouver(Long id) {
        if (id == null) {
            return Mono.empty();
        }
        return medicaments.findById(id)
                .filter(m -> m.getPharmacieId() != null)
                .filterWhen(m -> stocks.findByMedicamentIdAndPharmacieId(m.getId(), m.getPharmacieId())
                        .map(Stock::estActive)
                        .defaultIfEmpty(false))
                .filterWhen(m -> pharmacies.findById(m.getPharmacieId())
                        .map(Pharmacie::estValidee)
                        .defaultIfEmpty(false))
                .map(m -> new ProduitReference(m.getId(), m.getDenomination(), m.getFormeGalenique(),
                        m.getDosage(), Boolean.TRUE.equals(m.getExigeOrdonnance())));
    }
}
