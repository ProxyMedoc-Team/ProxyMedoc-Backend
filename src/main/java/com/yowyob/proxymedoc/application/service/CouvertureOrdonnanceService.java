package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.CouvertureOrdonnanceUseCase;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.OffreDetaillee;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Geo;
import reactor.core.publisher.Mono;

@Service
public class CouvertureOrdonnanceService implements CouvertureOrdonnanceUseCase {

    private final PrescriptionsUseCase prescriptions;
    private final PharmacieRepositoryPort pharmacies;
    private final StockRepositoryPort stocks;
    private final MedicamentRepositoryPort medicaments;

    public CouvertureOrdonnanceService(PrescriptionsUseCase prescriptions, PharmacieRepositoryPort pharmacies,
                                       StockRepositoryPort stocks, MedicamentRepositoryPort medicaments) {
        this.prescriptions = prescriptions;
        this.pharmacies = pharmacies;
        this.stocks = stocks;
        this.medicaments = medicaments;
    }

    @Override
    public Mono<List<Couverture>> couverture(UUID prescriptionId, Utilisateur patient, Double lat, Double lon,
                                             boolean partielles) {
        if (patient == null || !patient.estPatient()) {
            return Mono.error(new AccesRefuseException("Réservé au patient de l'ordonnance"));
        }
        if ((lat == null) != (lon == null)) {
            return Mono.error(new IllegalArgumentException("lat et lon vont ensemble"));
        }
        boolean avecPosition = lat != null && Geo.estAuCameroun(lat, lon);
        return prescriptions.obtenir(prescriptionId, patient)
                .flatMap(d -> {
                    if (!d.prescription().estDuPatient(patient)) {
                        return Mono.error(new AccesRefuseException("Réservé au patient de l'ordonnance"));
                    }
                    if (!d.prescription().estActive(LocalDate.now())) {
                        return Mono.error(new TransitionInterditeException("L'ordonnance n'est plus active"));
                    }
                    List<LignePrescription> aServir = d.lignes().stream().filter(l -> l.reliquat() > 0).toList();
                    if (aServir.isEmpty()) {
                        return Mono.just(List.<Couverture>of());
                    }
                    return offresParOfficine().map(parOfficine -> parOfficine.entrySet().stream()
                            .map(e -> couvrir(e.getKey(), e.getValue(), aServir,
                                    avecPosition ? lat : null, avecPosition ? lon : null))
                            .filter(c -> c.couvertes() > 0 && (partielles || c.complete()))
                            .sorted(ORDRE)
                            .toList());
                });
    }

    static final Comparator<Couverture> ORDRE = Comparator
            .comparing((Couverture c) -> !c.complete())
            .thenComparing(Comparator.comparingLong(Couverture::couvertes).reversed())
            .thenComparing(Couverture::distanceKm, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparingLong(Couverture::prixTotal)
            .thenComparing(c -> c.pharmacie().getId());

    /** Offres réservables des officines validées, groupées par officine. */
    private Mono<Map<Pharmacie, List<OffreDetaillee>>> offresParOfficine() {
        return pharmacies.findByStatut(StatutPharmacie.VALIDEE)
                .collectMap(Pharmacie::getId, Function.identity())
                .flatMap(validees -> stocks.findReservables()
                        .filter(s -> validees.containsKey(s.getPharmacieId()))
                        .collectList()
                        .flatMap(offres -> medicaments.findAllById(offres.stream().map(Stock::getMedicamentId).distinct().toList())
                                .collectMap(Medicament::getId)
                                .map(fiches -> offres.stream()
                                        .filter(s -> fiches.containsKey(s.getMedicamentId()))
                                        .map(s -> new OffreDetaillee(fiches.get(s.getMedicamentId()), s))
                                        .collect(Collectors.groupingBy(o -> validees.get(o.stock().getPharmacieId()))))));
    }

    /**
     * Une ligne est couverte si l'offre du même produit a au moins le reliquat en disponible. L'unité
     * de vente d'une offre est celle de la ligne (le catalogue compte en boîtes, flacons… vendus).
     */
    static Couverture couvrir(Pharmacie pharmacie, List<OffreDetaillee> offres, List<LignePrescription> lignes,
                              Double lat, Double lon) {
        List<LigneCouverte> resultat = lignes.stream()
                .map(l -> {
                    OffreDetaillee o = CorrespondanceService.choisir(offres, l);
                    return new LigneCouverte(l, o != null && o.stock().disponible() >= l.reliquat() ? o : null);
                })
                .toList();
        long prix = resultat.stream().filter(LigneCouverte::couverte)
                .mapToLong(lc -> (long) Objects.requireNonNullElse(lc.offre().stock().getPrixUnitaire(), 0) * lc.ligne().reliquat())
                .sum();
        Double distance = lat == null || pharmacie.getLatitude() == null || pharmacie.getLongitude() == null ? null
                : Geo.distanceKm(lat, lon, pharmacie.getLatitude(), pharmacie.getLongitude());
        return new Couverture(pharmacie, resultat, distance, prix);
    }
}
