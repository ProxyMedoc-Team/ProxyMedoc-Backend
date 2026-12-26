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
import com.yowyob.proxymedoc.domain.model.CleProduit;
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
                    return offresParOfficine(aServir).map(parOfficine -> parOfficine.entrySet().stream()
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

    /**
     * Offres réservables des officines validées, groupées par officine, limitées aux médicaments de
     * l'ordonnance : le filtre (dénomination normalisée) est fait en base, puis {@link #couvrir}
     * compare la clé complète (dénomination, dosage, forme). Seules les officines et fiches de ces
     * offres sont ensuite lues.
     */
    private Mono<Map<Pharmacie, List<OffreDetaillee>>> offresParOfficine(List<LignePrescription> lignes) {
        List<String> denominations = lignes.stream().map(l -> CleProduit.de(l).denomination())
                .filter(d -> !d.isEmpty()).distinct().toList();
        if (denominations.isEmpty()) {
            return Mono.just(Map.of());
        }
        return stocks.findReservablesValideesParDenominations(denominations).collectList()
                .flatMap(offres -> offres.isEmpty() ? Mono.just(Map.<Pharmacie, List<OffreDetaillee>>of())
                        : Mono.zip(
                                pharmacies.findAllById(offres.stream().map(Stock::getPharmacieId).distinct().toList())
                                        .filter(p -> p.getStatut() == StatutPharmacie.VALIDEE)
                                        .collectMap(Pharmacie::getId, Function.identity()),
                                medicaments.findAllById(offres.stream().map(Stock::getMedicamentId).distinct().toList())
                                        .collectMap(Medicament::getId))
                        .map(t -> offres.stream()
                                .filter(s -> t.getT1().containsKey(s.getPharmacieId()) && t.getT2().containsKey(s.getMedicamentId()))
                                .map(s -> new OffreDetaillee(t.getT2().get(s.getMedicamentId()), s))
                                .collect(Collectors.groupingBy(o -> t.getT1().get(o.stock().getPharmacieId())))));
    }

    /**
     * Une ligne est couverte si l'offre du même produit est vendue dans l'unité de la ligne (boîte,
     * flacon… : le reliquat et le prix sont comptés dans cette unité) et en a au moins le reliquat en
     * disponible. Aucune conversion entre unités : une offre d'une autre unité, ou sans unité
     * renseignée, ne couvre pas la ligne.
     */
    static Couverture couvrir(Pharmacie pharmacie, List<OffreDetaillee> offres, List<LignePrescription> lignes,
                              Double lat, Double lon) {
        List<LigneCouverte> resultat = lignes.stream()
                .map(l -> {
                    OffreDetaillee o = CorrespondanceService.choisir(offres, l);
                    return new LigneCouverte(l, o != null && o.stock().estVendueEn(l.getUnite())
                            && o.stock().disponible() >= l.reliquat() ? o : null);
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
