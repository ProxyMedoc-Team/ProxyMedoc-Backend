package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/** IDN-06 / IDN-08 : appartenance, contexte actif, vue en contexte. */
class MembreOfficineTest {

    @Test
    void lInvitationNormaliseLEmailEtPrendPreparateurParDefaut() {
        MembreOfficine m = MembreOfficine.inviter(10L, "  Paul.Prep@Test.CM ", null, 2L, LocalDateTime.now());
        assertThat(m.getEmail()).isEqualTo("paul.prep@test.cm");
        assertThat(m.getRole()).isEqualTo(RoleOfficine.PREPARATEUR);
        assertThat(m.getStatut()).isEqualTo(StatutMembre.INVITE);
        assertThatThrownBy(() -> MembreOfficine.inviter(10L, "pas-un-email", null, 2L, LocalDateTime.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MembreOfficine.inviter(10L, " ", null, 2L, LocalDateTime.now()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(RoleOfficine.lire("préparateur")).isEqualTo(RoleOfficine.PREPARATEUR);
        assertThat(RoleOfficine.lire("titulaire")).isEqualTo(RoleOfficine.TITULAIRE);
        assertThatThrownBy(() -> RoleOfficine.lire("caissier")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lInvitationEstPourLeCompteDeCetEmailPuisPourSonId() {
        MembreOfficine m = MembreOfficine.inviter(10L, "patient5@test.cm", null, 2L, LocalDateTime.now());
        assertThat(m.estPour(Fixtures.patient(5))).isTrue();
        assertThat(m.estPour(Fixtures.patient(6))).isFalse();
        m.setUtilisateurId(6L);
        assertThat(m.estPour(Fixtures.patient(6))).isTrue();
        assertThat(m.estPour(Fixtures.patient(5))).isFalse();
    }

    @Test
    void leRetraitAnnuleUneInvitationOuRetireUnMembre() {
        MembreOfficine m = MembreOfficine.inviter(10L, "a@test.cm", null, 2L, LocalDateTime.now());
        assertThat(m.statutApresRetrait()).isEqualTo(StatutMembre.ANNULE);
        m.setStatut(StatutMembre.ACTIF);
        assertThat(m.statutApresRetrait()).isEqualTo(StatutMembre.RETIRE);
        assertThatThrownBy(m::verifierInvitation).isInstanceOf(TransitionInterditeException.class);
        m.setStatut(StatutMembre.RETIRE);
        assertThatThrownBy(m::statutApresRetrait).isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void leContexteSeLitEtSEcrit() {
        assertThat(ContexteActif.lire(null)).isNull();
        assertThat(ContexteActif.lire("n'importe quoi")).isNull();
        assertThat(ContexteActif.lire("OFFICINE:abc")).isNull();
        assertThat(ContexteActif.lire("PATIENT").estPatient()).isTrue();
        assertThat(ContexteActif.lire("OFFICINE:12").pharmacieId()).isEqualTo(12L);
        assertThat(ContexteActif.officine(12L).valeur()).isEqualTo("OFFICINE:12");
    }

    @Test
    void laVueEnContexteGardeLeRoleDuCompte() {
        Utilisateur compte = Fixtures.patient(5);
        Utilisateur vue = compte.enContexte(Role.PHARMACIE, 10L, RoleOfficine.PREPARATEUR);
        assertThat(vue.getRole()).isEqualTo(Role.PHARMACIE);
        assertThat(vue.getPharmacieId()).isEqualTo(10L);
        assertThat(vue.gere(10L)).isTrue();
        assertThat(vue.estTitulaire()).isFalse();
        assertThat(vue.roleDuCompte()).isEqualTo(Role.PATIENT);
        assertThat(vue.pharmacieDuCompte()).isNull();
        assertThat(vue.getEmail()).isEqualTo(compte.getEmail());
        // Le titulaire qui a ouvert l'officine, sans contexte particulier.
        assertThat(Fixtures.pharmacien(2, 10L).roleOfficine()).isEqualTo(RoleOfficine.TITULAIRE);
        assertThat(Fixtures.patient(1).roleOfficine()).isNull();
        // Un pharmacien qui agit comme patient.
        Utilisateur commePatient = Fixtures.pharmacien(2, 10L).enContexte(Role.PATIENT, 10L, RoleOfficine.TITULAIRE);
        assertThat(commePatient.estPatient()).isTrue();
        assertThat(commePatient.getPharmacieId()).isNull();
        assertThat(commePatient.roleOfficine()).isNull();
        assertThat(commePatient.pharmacieDuCompte()).isEqualTo(10L);
    }

    @Test
    void lePreparateurNeVoitPasLesOrdonnancesDeLOfficine() {
        Ordonnance o = new Ordonnance();
        o.setPharmacieId(10L);
        assertThat(o.estDeLaPharmacieDe(Fixtures.pharmacien(2, 10L))).isTrue();
        assertThat(o.estDeLaPharmacieDe(Fixtures.patient(5).enContexte(Role.PHARMACIE, 10L, RoleOfficine.PREPARATEUR))).isFalse();
        assertThat(o.estDeLaPharmacieDe(Fixtures.patient(5).enContexte(Role.PHARMACIE, 10L, RoleOfficine.TITULAIRE))).isTrue();
    }
}
