package com.yowyob.proxymedoc.adapter.out.kernel;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Le username envoyé au Kernel doit respecter son format : un email n'y est pas accepté. */
class KernelIdentifiantTest {

    /** Format exigé par le Kernel (PublicSignUpRequest.username). */
    private static final String FORMAT = "^[A-Za-z0-9](?:[A-Za-z0-9._-]{1,30}[A-Za-z0-9])$";

    @ParameterizedTest
    @ValueSource(strings = {
            "patient@test.cm",
            "Jean.Dupont+pharma@gmail.com",
            "a@b.cm",
            "..__--@x.cm",
            "un.nom.vraiment.tres.tres.long.pour.un.email@exemple.cm",
            "é@x.cm",
            "sans-arobase"
    })
    void lIdentifiantRespecteLeFormatDuKernel(String email) {
        String id = KernelIdentiteAdapter.identifiant(email);
        assertThat(id).matches(FORMAT).hasSizeLessThanOrEqualTo(32).doesNotContain("@");
    }

    @Test
    void leMemeEmailDonneToujoursLeMemeIdentifiant() {
        assertThat(KernelIdentiteAdapter.identifiant("Patient@Test.cm"))
                .isEqualTo(KernelIdentiteAdapter.identifiant(" patient@test.cm "));
    }

    @Test
    void deuxEmailsDeMemePartieLocaleNeSeConfondentPas() {
        assertThat(KernelIdentiteAdapter.identifiant("jean@gmail.com"))
                .startsWith("jean-")
                .isNotEqualTo(KernelIdentiteAdapter.identifiant("jean@yahoo.fr"));
    }
}
