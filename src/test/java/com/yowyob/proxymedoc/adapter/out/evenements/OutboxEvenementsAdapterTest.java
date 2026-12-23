package com.yowyob.proxymedoc.adapter.out.evenements;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.model.evenement.Evenement;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementsExemples;
import reactor.test.StepVerifier;
import tools.jackson.databind.json.JsonMapper;

/** NOT-01 : un événement écrit dans l'outbox se relit à l'identique (charge JSON). */
class OutboxEvenementsAdapterTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final OutboxEvenementsAdapter adapter = new OutboxEvenementsAdapter(null, json);

    @Test
    void chaqueEvenementDuCatalogueSeRelitALIdentique() {
        for (Evenement e : EvenementsExemples.tous()) {
            EvenementSortant relu = adapter.lire(1L, Evenements.type(e), json.writeValueAsString(e), 1);
            assertThat(relu.evenement()).as("%s", e).isEqualTo(e);
        }
    }

    @Test
    void lesTentativesRenduesSontCellesDesEssaisPrecedents() {
        Evenement e = EvenementsExemples.tous().getFirst();
        assertThat(adapter.lire(1L, Evenements.type(e), json.writeValueAsString(e), 3).tentatives()).isEqualTo(2);
    }

    @Test
    void unTypeInconnuOuUneChargeIllisibleDonnentUnEvenementVide() {
        assertThat(adapter.lire(1L, "Disparu", "{}", 1).evenement()).isNull();
        assertThat(adapter.lire(1L, "StockRevenu", "pas du json", 1).evenement()).isNull();
    }

    @Test
    void publierUnEvenementHorsCatalogueEstRefuse() {
        Evenement intrus = new Evenement() {
        };
        StepVerifier.create(adapter.publier(intrus)).expectError(IllegalArgumentException.class).verify();
    }
}
