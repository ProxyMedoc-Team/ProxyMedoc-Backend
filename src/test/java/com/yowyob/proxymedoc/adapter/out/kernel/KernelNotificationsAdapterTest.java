package com.yowyob.proxymedoc.adapter.out.kernel;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lecture tolérante des réponses du Kernel NOTIFICATION : le contrat exact n'étant pas encore
 * vérifié (étape 0), l'adaptateur accepte les variantes courantes de pagination et de champs.
 */
class KernelNotificationsAdapterTest {

    private final JsonMapper json = JsonMapper.builder().build();

    private JsonNode lire(String texte) {
        return json.readTree(texte);
    }

    @Test
    void unePagePaginéeAvecTotal() {
        var liste = KernelNotificationsAdapter.lireListe(lire("""
                {"content": [{"deliveryId": "d-1", "message": "Votre réservation n°42 est acceptée.",
                              "category": "RESERVATION", "createdAt": "2027-01-15T10:00:00Z", "read": false}],
                 "totalElements": 7}
                """));
        assertThat(liste.total()).isEqualTo(7);
        assertThat(liste.totalAnnonce()).isTrue();
        var n = liste.contenu().getFirst();
        assertThat(n.id()).isEqualTo("d-1");
        assertThat(n.type()).isEqualTo(TypeNotification.RESERVATION);
        assertThat(n.date()).isNotNull();
        assertThat(n.lue()).isFalse();
    }

    @Test
    void unTableauNuAvecDAutresNomsDeChamps() {
        var liste = KernelNotificationsAdapter.lireListe(lire("""
                [{"id": "d-2", "body": "Texte", "type": "INCONNU", "readAt": "2027-01-15T10:00:00"}]
                """));
        assertThat(liste.totalAnnonce()).isFalse();
        assertThat(liste.total()).isEqualTo(1);
        var n = liste.contenu().getFirst();
        assertThat(n.message()).isEqualTo("Texte");
        assertThat(n.type()).isNull();
        assertThat(n.lue()).isTrue();
    }

    @Test
    void leFiltreNonLuesEstReappliqueSiLeKernelLIgnore() {
        var liste = KernelNotificationsAdapter.lireListe(lire("""
                {"items": [{"id": "a", "read": true}, {"id": "b", "read": false}]}
                """)).sansLues();
        assertThat(liste.contenu()).extracting(n -> n.id()).containsExactly("b");
    }

    @Test
    void leCorpsDeLivraisonPorteLaCleDIdempotence() {
        var corps = KernelNotificationsAdapter.corpsLivraison("sub-1", TypeNotification.COMPTE, "Texte", "evt-1-2");
        assertThat(corps).containsEntry("recipientUserId", "sub-1").containsEntry("idempotencyKey", "evt-1-2")
                .containsEntry("category", "COMPTE");
    }
}
