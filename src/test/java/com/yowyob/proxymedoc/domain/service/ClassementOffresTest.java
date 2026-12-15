package com.yowyob.proxymedoc.domain.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.Offre;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.OffreClassee;

class ClassementOffresTest {

    private static Offre offre(long pharmacieId, double lat, double lon, String nom, String dosage, double prix) {
        Pharmacie p = pharmacie(pharmacieId, StatutPharmacie.VALIDEE);
        p.setLatitude(lat);
        p.setLongitude(lon);
        return new Offre(stock(pharmacieId, pharmacieId * 10, pharmacieId, 5, prix),
                medicament(pharmacieId * 10, pharmacieId, nom, dosage), p);
    }

    @Test
    void ignoreLesAccentsEtLesAutresMedicaments() {
        List<Offre> offres = List.of(offre(1, 3.87, 11.52, "Paracétamol", "500 mg", 500),
                offre(2, 3.87, 11.52, "Ibuprofène", "400 mg", 300));
        assertThat(ClassementOffres.filtrer(offres, "paracetamol", false))
                .extracting(o -> o.medicament().getDenomination()).containsExactly("Paracétamol");
    }

    @Test
    void leDosageDemandePasseDAbordPuisLeMeilleurScore() {
        Offre loinCher = offre(1, 4.05, 9.70, "Paracétamol", "500 mg", 900);
        Offre procheBonMarche = offre(2, 3.87, 11.52, "Paracétamol", "500 mg", 400);
        Offre mauvaisDosage = offre(3, 3.87, 11.52, "Paracétamol", "1 g", 100);
        List<OffreClassee> res = ClassementOffres.classer(List.of(loinCher, mauvaisDosage, procheBonMarche),
                "paracetamol 500", 3.8667, 11.5167, Map.of());
        assertThat(res).extracting(e -> e.offre().pharmacie().getId()).containsExactly(2L, 1L, 3L);
        assertThat(res.get(0).distanceSource()).isEqualTo("haversine");
    }

    @Test
    void laDistanceRoutiereEstUtiliseeQuandElleEstConnue() {
        Offre o = offre(1, 3.87, 11.52, "Paracétamol", "500 mg", 500);
        OffreClassee e = ClassementOffres.classer(List.of(o), "paracetamol", 3.8667, 11.5167, Map.of(1L, 7.5)).get(0);
        assertThat(e.distance()).isEqualTo(7.5);
        assertThat(e.distanceSource()).isEqualTo("ors");
    }

    @Test
    void geoReconnaitLeCameroun() {
        assertThat(Geo.estAuCameroun(3.8667, 11.5167)).isTrue();
        assertThat(Geo.estAuCameroun(48.85, 2.35)).isFalse();
        assertThat(Geo.distanceKm(3.8667, 11.5167, 4.0511, 9.7679)).isBetween(190.0, 215.0);
    }
}
