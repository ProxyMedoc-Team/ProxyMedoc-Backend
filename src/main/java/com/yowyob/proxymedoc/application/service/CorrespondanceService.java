package com.yowyob.proxymedoc.application.service;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.CorrespondancesUseCase;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.OffreDetaillee;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.CleProduit;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

@Service
public class CorrespondanceService implements CorrespondancesUseCase {

    private final MedicamentRepositoryPort medicaments;
    private final StockRepositoryPort stocks;
    private final PrescriptionsUseCase prescriptions;

    public CorrespondanceService(MedicamentRepositoryPort medicaments, StockRepositoryPort stocks,
                                 PrescriptionsUseCase prescriptions) {
        this.medicaments = medicaments;
        this.stocks = stocks;
        this.prescriptions = prescriptions;
    }

    @Override
    public Mono<OffreDetaillee> offreCorrespondante(Long pharmacieId, LignePrescription ligne) {
        if (pharmacieId == null || ligne == null) {
            return Mono.empty();
        }
        return offresActives(pharmacieId).flatMap(offres -> Mono.justOrEmpty(choisir(offres, ligne)));
    }

    @Override
    public Mono<List<Correspondance>> correspondances(UUID prescriptionId, Utilisateur officine) {
        if (officine == null || officine.getPharmacieId() == null || !officine.gere(officine.getPharmacieId())) {
            return Mono.error(new AccesRefuseException("Réservé à l'officine à qui l'ordonnance est transmise"));
        }
        Long pharmacieId = officine.getPharmacieId();
        return prescriptions.obtenir(prescriptionId, officine)
                .zipWith(offresActives(pharmacieId))
                .map(t -> t.getT1().lignes().stream()
                        .map(l -> new Correspondance(l, choisir(t.getT2(), l)))
                        .toList());
    }

    /** Les offres actives du catalogue, chacune avec sa fiche. */
    private Mono<List<OffreDetaillee>> offresActives(Long pharmacieId) {
        return stocks.findByPharmacieId(pharmacieId)
                .filter(Stock::estActive)
                .collectMap(Stock::getMedicamentId, Function.identity())
                .flatMap(parMedicament -> medicaments.findByPharmacieId(pharmacieId)
                        .filter(m -> parMedicament.containsKey(m.getId()))
                        .map(m -> new OffreDetaillee(m, parMedicament.get(m.getId())))
                        .collectList());
    }

    /** La fiche désignée par la ligne si elle est dans ce catalogue, sinon la plus ancienne de même clé. */
    static OffreDetaillee choisir(List<OffreDetaillee> offres, LignePrescription ligne) {
        CleProduit cle = CleProduit.de(ligne);
        if (cle.denomination().isEmpty()) {
            return null;
        }
        return offres.stream()
                .filter(o -> cle.equals(CleProduit.de(o.medicament())))
                .min(Comparator.comparing((OffreDetaillee o) -> !Objects.equals(o.medicament().getId(), ligne.getReferentielId()))
                        .thenComparing(o -> o.medicament().getId(), Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(null);
    }
}
