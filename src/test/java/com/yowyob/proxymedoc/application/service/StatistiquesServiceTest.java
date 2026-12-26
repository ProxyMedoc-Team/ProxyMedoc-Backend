package com.yowyob.proxymedoc.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.StatistiquesRepositoryPort.RechercheBrute;

/** ADM-01 : seuil d'anonymat de 5 sur chaque compteur et sur les termes recherchés. */
class StatistiquesServiceTest {

    @Test
    void lesCompteursDe1A4SontMasquesEtListesJusqueDansLesSousTableaux() {
        Map<String, Object> brut = new LinkedHashMap<>();
        brut.put("patients", 120L);
        brut.put("medecins", 3L);
        brut.put("ordonnances", Map.of("EMISE", 7L, "ANNULEE", 2L));
        brut.put("reservations", Map.of());
        List<String> masques = new ArrayList<>();

        Map<String, Object> stats = StatistiquesService.anonymiser(brut, "", masques);

        assertThat(stats.get("patients")).isEqualTo(120L);
        assertThat(stats.get("medecins")).isNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> ordonnances = (Map<String, Object>) stats.get("ordonnances");
        assertThat(ordonnances.get("EMISE")).isEqualTo(7L);
        assertThat(ordonnances.get("ANNULEE")).isNull();
        assertThat(masques).containsExactlyInAnyOrder("medecins", "ordonnances.ANNULEE");
    }

    @Test
    void unTermeNApparaitQueSiCinqComptesDifferentsLOntCherche() {
        List<RechercheBrute> liste = new ArrayList<>();
        // « Paracétamol » : 5 comptes, écrit de façons différentes.
        for (long u = 1; u <= 5; u++) {
            liste.add(new RechercheBrute(u % 2 == 0 ? "PARACETAMOL " : "paracétamol", u));
        }
        liste.add(new RechercheBrute("paracetamol", 1L));
        // « Amoxicilline » : beaucoup de recherches, mais 4 comptes et des visiteurs anonymes.
        for (long u = 1; u <= 4; u++) {
            liste.add(new RechercheBrute("amoxicilline", u));
        }
        for (int i = 0; i < 20; i++) {
            liste.add(new RechercheBrute("amoxicilline", null));
        }

        List<Map<String, Object>> top = StatistiquesService.plusRecherches(liste);

        assertThat(top).hasSize(1);
        assertThat(top.get(0)).containsEntry("terme", "paracetamol").containsEntry("personnes", 5L)
                .containsEntry("recherches", 6L);
    }
}
