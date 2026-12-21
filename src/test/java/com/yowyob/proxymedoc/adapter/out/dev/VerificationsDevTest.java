package com.yowyob.proxymedoc.adapter.out.dev;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Canal;

/** IDN-01 en développement : défis en mémoire, usage unique, 5 essais. */
class VerificationsDevTest {

    private final DevIdentiteAdapter.Verifications verifications = new DevIdentiteAdapter.Verifications();

    @Test
    void codeSmsAUsageUnique() {
        var v = verifications.ouvrir(Canal.TELEPHONE);
        assertThat(v.codeDev()).matches("\\d{6}");
        assertThat(verifications.confirmer(Canal.TELEPHONE, v.defi(), v.codeDev())).isTrue();
        assertThat(verifications.confirmer(Canal.TELEPHONE, v.defi(), v.codeDev())).isFalse();
    }

    @Test
    void cinqEssaisAuPlus() {
        var v = verifications.ouvrir(Canal.TELEPHONE);
        String faux = v.codeDev().equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            assertThat(verifications.confirmer(Canal.TELEPHONE, v.defi(), faux)).isFalse();
        }
        assertThat(verifications.confirmer(Canal.TELEPHONE, v.defi(), v.codeDev())).isFalse();
    }

    @Test
    void lienEmailEtCanalVerifie() {
        var v = verifications.ouvrir(Canal.EMAIL);
        assertThat(verifications.confirmer(Canal.TELEPHONE, v.codeDev(), v.codeDev())).isFalse();
        assertThat(verifications.confirmer(Canal.EMAIL, v.codeDev(), null)).isTrue();
        assertThat(verifications.confirmer(Canal.EMAIL, null, null)).isFalse();
    }
}
