package com.yowyob.proxymedoc.domain.model;

import static com.yowyob.proxymedoc.domain.model.Fixtures.patient;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class UtilisateurTest {

    private static final LocalDate AUJOURDHUI = LocalDate.of(2026, 12, 19);

    @Test
    void nullLaisseInchangeEtVideEfface() {
        Utilisateur u = patient(1);
        u.setNom("Mballa");
        u.setPrenom("Awa");
        u.setTelephone("690000000");
        u.majProfil(null, null, "", "2000-05-17", AUJOURDHUI);
        assertThat(u.getNom()).isEqualTo("Mballa");
        assertThat(u.getPrenom()).isEqualTo("Awa");
        assertThat(u.getTelephone()).isNull();
        assertThat(u.getDateNaissance()).isEqualTo(LocalDate.of(2000, 5, 17));
        u.majProfil(" Ndzi ", null, "+237 6 90 00 00 01", "", AUJOURDHUI);
        assertThat(u.getNom()).isEqualTo("Ndzi");
        assertThat(u.getTelephone()).isEqualTo("+237 6 90 00 00 01");
        assertThat(u.getDateNaissance()).isNull();
    }

    @Test
    void controles() {
        Utilisateur u = patient(1);
        u.setNom("Mballa");
        u.setPrenom(null);
        assertThatThrownBy(() -> u.majProfil("", null, null, null, AUJOURDHUI)).hasMessageContaining("requis");
        assertThatThrownBy(() -> u.majProfil(null, null, "abc", null, AUJOURDHUI)).hasMessageContaining("téléphone");
        assertThatThrownBy(() -> u.majProfil(null, null, null, "17/05/2000", AUJOURDHUI)).hasMessageContaining("AAAA-MM-JJ");
        assertThatThrownBy(() -> u.majProfil(null, null, null, "2027-01-01", AUJOURDHUI)).hasMessageContaining("invalide");
        assertThatThrownBy(() -> u.majProfil("x".repeat(101), null, null, null, AUJOURDHUI)).hasMessageContaining("100");
        assertThat(u.getNom()).isEqualTo("Mballa");
    }
}
