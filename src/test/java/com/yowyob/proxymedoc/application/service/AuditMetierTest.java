package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditMetierTest {

    @Test
    void uneActionSansUtilisateurEstEnregistreeSousLActeurSysteme() {
        var capture = AuditMetierTestSupport.capturer();
        capture.audit().enregistrer(null, "OFFICINE", 10L, "MOUVEMENT_STOCK", 3L, "STOCK_MOUVEMENT_APPLIQUE",
                null, "ENTREE").block();
        assertThat(capture.evenements()).singleElement().satisfies(e -> {
            assertThat(e.acteurId()).isEqualTo(AuditMetier.ACTEUR_SYSTEME);
            assertThat(e.role()).isEqualTo(AuditMetier.ROLE_SYSTEME);
        });
    }

    @Test
    void unRefusEstEnregistreSansCheminNiMessage() {
        var capture = AuditMetierTestSupport.capturer();
        String correlation = UUID.randomUUID().toString();
        capture.audit().enregistrerRefus(patient(5), "DELETE", "404-tiers", correlation).block();
        capture.audit().enregistrerRefus(null, "GET", "403-role", correlation).block();

        assertThat(capture.evenements()).hasSize(2);
        var connu = capture.evenements().get(0);
        assertThat(connu.acteurId()).isEqualTo("5");
        assertThat(connu.action()).isEqualTo("ACCES_REFUSE");
        assertThat(connu.objetType()).isEqualTo("REQUETE");
        assertThat(connu.objetId()).isEqualTo(correlation);
        assertThat(connu.ancienStatut()).isEqualTo("DELETE");
        assertThat(connu.nouveauStatut()).isEqualTo("REFUS_404_TIERS");
        var anonyme = capture.evenements().get(1);
        assertThat(anonyme.acteurId()).isEqualTo(AuditMetier.ACTEUR_SYSTEME);
        assertThat(anonyme.role()).isEqualTo(AuditMetier.ROLE_ANONYME);
        assertThat(anonyme.nouveauStatut()).isEqualTo("REFUS_403_ROLE");
    }
}
