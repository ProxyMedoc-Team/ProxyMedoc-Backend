package com.yowyob.proxymedoc.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import com.yowyob.proxymedoc.domain.model.PrescriptionCloturee;
import com.yowyob.proxymedoc.domain.model.StatutPrescription;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import com.yowyob.proxymedoc.domain.model.evenement.Evenement;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.AgrementDecide;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnanceDelivree;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockAlerte;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockRevenu;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementsExemples;
import com.yowyob.proxymedoc.domain.model.evenement.NotificationPrevue;

/** NOT-01 : destinataires et neutralité des messages, événement par événement. */
class MessagesNeutresTest {

    @Test
    void chaqueTypeDuCatalogueAUnExemple() {
        var exemples = EvenementsExemples.tous().stream().map(Object::getClass).collect(Collectors.toSet());
        assertThat(exemples).containsAll(Evenements.TYPES);
    }

    /**
     * Les événements ne portent jamais le nom d'un produit : aucun message ne peut en contenir. On
     * vérifie en plus qu'aucun texte n'emploie un vocabulaire clinique.
     */
    @Test
    void aucunMessageNeContientDeDonneeClinique() {
        for (Evenement e : EvenementsExemples.tous()) {
            for (NotificationPrevue n : MessagesNeutres.pour(e)) {
                String m = n.message().toLowerCase();
                assertThat(m).as("%s", e).isNotBlank()
                        .doesNotContain("amoxicilline", "paracétamol", "diagnostic", "mg ", "comprimé", "posologie");
            }
        }
    }

    @Test
    void chaqueExempleNotifieSaufLeRetourDeStockGerePlusLoin() {
        for (Evenement e : EvenementsExemples.tous()) {
            if (e instanceof StockRevenu) {
                assertThat(MessagesNeutres.pour(e)).isEmpty();
            } else {
                assertThat(MessagesNeutres.pour(e)).as("%s", e).isNotEmpty();
            }
        }
    }

    @Test
    void uneDemandeDeReservationVaALOfficineEtLaReponseAuPatient() {
        assertThat(cibles(new ReservationChangee(42L, 1L, 10L, StatutReservation.EN_ATTENTE, null)))
                .containsExactly(new Cible.Officine(10L));
        assertThat(cibles(new ReservationChangee(42L, 1L, 10L, StatutReservation.VALIDE, null)))
                .containsExactly(new Cible.Compte(1L));
        assertThat(MessagesNeutres.pour(new ReservationChangee(42L, 1L, 10L, StatutReservation.RETIREE, null))).isEmpty();
    }

    @Test
    void leRefusNeReprendPasLeMotif() {
        var n = MessagesNeutres.pour(new ReservationChangee(42L, 1L, 10L, StatutReservation.REFUSEE, null)).getFirst();
        assertThat(n.message()).contains("n°42").contains("Ouvrez-la");
    }

    @Test
    void lePrescripteurApprendSeulementQueLOrdonnanceEstDelivree() {
        var n = MessagesNeutres.pour(new OrdonnanceDelivree("ORD-2027-000042", 7L)).getFirst();
        assertThat(n.cible()).isEqualTo(new Cible.Compte(7L));
        assertThat(n.message()).isEqualTo("L'ordonnance ORD-2027-000042 a été entièrement délivrée.");
    }

    @Test
    void laClotureSansPartagePrevientSeulementLePatient() {
        assertThat(cibles(new PrescriptionCloturee(UUID.randomUUID(), StatutPrescription.EXPIREE, null, "C", 1L)))
                .containsExactly(new Cible.Compte(1L));
        assertThat(cibles(new PrescriptionCloturee(UUID.randomUUID(), StatutPrescription.EXPIREE, 10L, "C", 1L)))
                .containsExactly(new Cible.Compte(1L), new Cible.Officine(10L));
    }

    @Test
    void lAlerteDeStockVaAuPersonnelDeCetteOfficineSeulement() {
        var n = MessagesNeutres.pour(new StockAlerte(10L, 3L, true, 0, 5)).getFirst();
        assertThat(n.cible()).isEqualTo(new Cible.Officine(10L));
        assertThat(n.type()).isEqualTo(TypeNotification.RUPTURE_STOCK);
        assertThat(n.message()).contains("offre n°3");
    }

    @Test
    void lAgrementPrevientLOfficineEtLeDemandeur() {
        assertThat(cibles(new AgrementDecide(10L, 1L, "Pharmacie du Lac", DecisionAgrement.REJETER, "RCCM illisible")))
                .containsExactly(new Cible.Officine(10L), new Cible.Compte(1L));
    }

    private static List<Cible> cibles(Evenement e) {
        return MessagesNeutres.pour(e).stream().map(NotificationPrevue::cible).toList();
    }
}
