package com.yowyob.proxymedoc.domain.model;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

class PrescriptionTest {

    private final Utilisateur medecin = medecin(7);
    private final Utilisateur patient = patient(1);
    private final LocalDateTime maintenant = LocalDateTime.of(2026, 12, 17, 10, 0);
    private final LocalDate aujourdHui = maintenant.toLocalDate();

    private Prescription brouillon() {
        return Prescription.creer(medecin, patient, maintenant);
    }

    private List<LignePrescription> lignes(Prescription p, int quantite) {
        return List.of(LignePrescription.creer(p.getId(), 1, produit(5, "Amoxicilline"), "1 cp matin et soir",
                "7 jours", quantite, "boîte"));
    }

    private Prescription emise() {
        Prescription p = brouillon();
        p.emettre(medecin, true, lignes(p, 2), 42, null, maintenant);
        return p;
    }

    @Test
    void seulUnMedecinRedigePourUnPatient() {
        assertThatThrownBy(() -> Prescription.creer(patient(2), patient, maintenant)).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> Prescription.creer(medecin, pharmacien(3, 10L), maintenant))
                .isInstanceOf(IllegalArgumentException.class);
        Prescription p = brouillon();
        assertThat(p.getId()).isNotNull();
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.BROUILLON);
        assertThat(p.getVersion()).as("nouvelle entité pour Spring Data").isNull();
    }

    @Test
    void lEmissionVerrouilleEtAttribueCodeEmpreinteEtExpiration() {
        Prescription p = emise();

        assertThat(p.getStatut()).isEqualTo(StatutPrescription.EMISE);
        assertThat(p.getCode()).isEqualTo("ORD-2026-000042");
        assertThat(p.getEmpreinte()).hasSize(64).matches("[0-9a-f]+");
        assertThat(p.getDateExpiration()).isEqualTo(aujourdHui.plusDays(Prescription.EXPIRATION_PAR_DEFAUT_JOURS));
        assertThatThrownBy(() -> p.verifierModifiable(medecin)).isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void lEmpreinteChangeSiLeContenuPrescritChange() {
        Prescription p = emise();
        String empreinte = p.getEmpreinte();
        assertThat(p.calculerEmpreinte(lignes(p, 2))).isEqualTo(empreinte);
        assertThat(p.calculerEmpreinte(lignes(p, 3))).isNotEqualTo(empreinte);
    }

    @Test
    void sansHabilitationNiLigneOnNEmetPas() {
        Prescription p = brouillon();
        assertThatThrownBy(() -> p.emettre(medecin, false, lignes(p, 1), 1, null, maintenant))
                .isInstanceOf(AccesRefuseException.class).hasMessageContaining("habilitation");
        assertThatThrownBy(() -> p.emettre(medecin, true, List.of(), 1, null, maintenant))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> p.emettre(medecin(8), true, lignes(p, 1), 1, null, maintenant))
                .isInstanceOf(AccesRefuseException.class);
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.BROUILLON);
    }

    @Test
    void lExpirationDoitTomberDansLAnnee() {
        Prescription p = brouillon();
        assertThatThrownBy(() -> p.emettre(medecin, true, lignes(p, 1), 1, aujourdHui, maintenant))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> p.emettre(medecin, true, lignes(p, 1), 1, aujourdHui.plusDays(366), maintenant))
                .isInstanceOf(IllegalArgumentException.class);
        p.emettre(medecin, true, lignes(p, 1), 1, aujourdHui.plusDays(30), maintenant);
        assertThat(p.getDateExpiration()).isEqualTo(aujourdHui.plusDays(30));
    }

    @Test
    void visibiliteSelonLActeur() {
        Prescription p = brouillon();
        Utilisateur officine = pharmacien(3, 10L);
        assertThat(p.estVisiblePar(medecin, false, aujourdHui)).isTrue();
        assertThat(p.estVisiblePar(patient, false, aujourdHui)).as("brouillon caché au patient").isFalse();

        p.emettre(medecin, true, lignes(p, 1), 1, null, maintenant);
        assertThat(p.estVisiblePar(patient, false, aujourdHui)).isTrue();
        assertThat(p.estVisiblePar(patient(2), false, aujourdHui)).isFalse();
        assertThat(p.estVisiblePar(medecin(8), false, aujourdHui)).isFalse();
        assertThat(p.estVisiblePar(admin(9), false, aujourdHui)).as("jamais l'admin").isFalse();
        assertThat(p.estVisiblePar(officine, false, aujourdHui)).isFalse();
        assertThat(p.estVisiblePar(officine, true, aujourdHui)).isTrue();
        assertThat(p.estVisiblePar(officine, true, p.getDateExpiration().plusDays(1)))
                .as("plus d'accès une fois expirée").isFalse();
    }

    @Test
    void lEtatDelivreEstCalculeParLigne() {
        Prescription p = emise();
        List<LignePrescription> lignes = lignes(p, 2);
        assertThat(p.etat(lignes)).isEqualTo(EtatPrescription.EMISE);

        lignes.get(0).setQuantiteDelivree(1);
        assertThat(p.etat(lignes)).isEqualTo(EtatPrescription.PARTIELLEMENT_DELIVREE);

        lignes.get(0).setQuantiteDelivree(2);
        assertThat(p.etat(lignes)).isEqualTo(EtatPrescription.TOTALEMENT_DELIVREE);
    }

    @Test
    void lAnnulationExigeLAuteurUnMotifEtUnReliquat() {
        Prescription p = emise();
        List<LignePrescription> lignes = lignes(p, 2);
        assertThatThrownBy(() -> p.annuler(medecin(8), "erreur", lignes)).isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> p.annuler(medecin, " ", lignes)).isInstanceOf(IllegalArgumentException.class);

        lignes.get(0).setQuantiteDelivree(2);
        assertThatThrownBy(() -> p.annuler(medecin, "erreur", lignes)).isInstanceOf(TransitionInterditeException.class);

        lignes.get(0).setQuantiteDelivree(1);
        p.annuler(medecin, " Erreur de dosage ", lignes);
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.ANNULEE);
        assertThat(p.getMotifAnnulation()).isEqualTo("Erreur de dosage");
        assertThat(p.etat(lignes)).isEqualTo(EtatPrescription.ANNULEE);
    }

    @Test
    void uneOrdonnanceEmiseExpireApresSaDate() {
        Prescription p = emise();
        assertThat(p.expirerSiDepassee(p.getDateExpiration())).as("le dernier jour est valable").isFalse();
        assertThat(p.expirerSiDepassee(p.getDateExpiration().plusDays(1))).isTrue();
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.EXPIREE);
        assertThat(brouillon().expirerSiDepassee(aujourdHui.plusYears(2))).as("un brouillon n'expire pas").isFalse();
    }

    @Test
    void uneLigneValideSesQuantitesEtCalculeSonReliquat() {
        assertThatThrownBy(() -> LignePrescription.creer(null, 1, produit(5, "X"), "1 cp", null, 0, "boîte"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LignePrescription.creer(null, 1, null, "1 cp", null, 1, "boîte"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("référentiel");
        assertThatThrownBy(() -> LignePrescription.creer(null, 1, produit(5, "X"), " ", null, 1, "boîte"))
                .isInstanceOf(IllegalArgumentException.class);

        LignePrescription l = LignePrescription.creer(null, 1, produit(5, "Amoxicilline"), "1 cp", null, 5, "boîte");
        l.setQuantiteEngagee(2);
        l.setQuantiteDelivree(1);
        assertThat(l.reliquat()).isEqualTo(2);
        assertThat(l.getDenomination()).isEqualTo("Amoxicilline");
    }

    @Test
    void unPartageNeSeFermeQuUneFois() {
        Partage partage = Partage.ouvrir(emise().getId(), 10L, maintenant);
        assertThat(partage.estActif()).isTrue();
        partage.revoquer(maintenant);
        assertThat(partage.getStatut()).isEqualTo(StatutPartage.REVOQUE);
        assertThat(partage.getDateFin()).isEqualTo(maintenant);
        assertThatThrownBy(() -> partage.terminer(maintenant)).isInstanceOf(TransitionInterditeException.class);
    }

    // ------------------------------------------------------------------ ORD-05

    @Test
    void laCorrectionCreeUnBrouillonLieEtMarqueLAncienneRemplacee() {
        Prescription p = emise();
        Prescription nouvelle = p.remplacer(medecin, lignes(p, 2), maintenant);

        assertThat(p.getStatut()).isEqualTo(StatutPrescription.REMPLACEE);
        assertThat(p.etat(List.of())).isEqualTo(EtatPrescription.REMPLACEE);
        assertThat(p.getRemplaceeParId()).isEqualTo(nouvelle.getId());
        assertThat(nouvelle.getRemplaceId()).isEqualTo(p.getId());
        assertThat(nouvelle.estBrouillon()).isTrue();
        assertThat(nouvelle.getOrigine()).isEqualTo(OrigineOrdonnance.ELECTRONIQUE);
        assertThat(nouvelle.getPatientId()).isEqualTo(p.getPatientId());
        assertThat(nouvelle.estDuMedecin(medecin)).isTrue();
        assertThat(nouvelle.getCode()).isNull();
        // L'ancienne version ne peut plus être corrigée une seconde fois.
        assertThatThrownBy(() -> p.remplacer(medecin, List.of(), maintenant)).isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void laCorrectionEstRefuseeApresDelivranceAvecEngagementOuParUnAutre() {
        Prescription p = emise();
        List<LignePrescription> lignes = lignes(p, 2);

        assertThatThrownBy(() -> brouillon().remplacer(medecin, List.of(), maintenant))
                .isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(() -> p.remplacer(medecin(8), lignes, maintenant)).isInstanceOf(AccesRefuseException.class);

        lignes.get(0).setQuantiteEngagee(1);
        assertThatThrownBy(() -> p.remplacer(medecin, lignes, maintenant))
                .isInstanceOf(TransitionInterditeException.class).hasMessageContaining("réservation");

        lignes.get(0).setQuantiteEngagee(0);
        lignes.get(0).setQuantiteDelivree(1);
        assertThatThrownBy(() -> p.remplacer(medecin, lignes, maintenant))
                .isInstanceOf(TransitionInterditeException.class).hasMessageContaining("délivrée");

        assertThatThrownBy(() -> p.remplacer(medecin, List.of(),
                maintenant.plusDays(Prescription.EXPIRATION_PAR_DEFAUT_JOURS + 1)))
                .isInstanceOf(TransitionInterditeException.class).hasMessageContaining("expirée");
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.EMISE);
    }

    // ------------------------------------------------------------------ PAP-03

    private Ordonnance papier(ResultatVerification resultat) {
        Ordonnance o = Ordonnance.envoyer(1L, 10L, "/uploads/x.pdf", "abc", false);
        o.setId(8L);
        if (resultat != null) {
            o.verifier(pharmacien(2, 10L), resultat, "motif", maintenant);
        }
        return o;
    }

    @Test
    void laTranscriptionDonneUneOrdonnanceNumeriseeEmiseSansMedecinNiSignature() {
        Prescription p = Prescription.transcrire(papier(ResultatVerification.CONFORME), pharmacien(2, 10L), 5, maintenant);

        assertThat(p.estNumerisee()).isTrue();
        assertThat(p.getStatut()).isEqualTo(StatutPrescription.EMISE);
        assertThat(p.getCode()).isEqualTo("NUM-2026-000005");
        assertThat(p.getMedecinId()).isNull();
        assertThat(p.getEmpreinte()).isNull();
        assertThat(p.mention()).isEqualTo(Prescription.MENTION_NUMERISEE);
        assertThat(p.getTranscripteurId()).isEqualTo(2L);
        assertThat(p.getDateExpiration()).isEqualTo(aujourdHui.plusDays(Prescription.EXPIRATION_PAR_DEFAUT_JOURS));
        assertThat(p.estVisiblePar(patient, false, aujourdHui)).isTrue();
        assertThat(p.estVisiblePar(pharmacien(2, 10L), true, aujourdHui)).isTrue();
        assertThat(p.estVisiblePar(medecin, false, aujourdHui)).isFalse();
        // Pas de prescripteur : ni annulation ni correction par un médecin.
        assertThatThrownBy(() -> p.annuler(medecin, "x", List.of())).isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(() -> p.remplacer(medecin, List.of(), maintenant)).isInstanceOf(TransitionInterditeException.class);
    }

    @Test
    void laTranscriptionExigeLOfficineDestinataireEtUneVerificationConforme() {
        assertThatThrownBy(() -> Prescription.transcrire(papier(ResultatVerification.CONFORME), pharmacien(3, 11L), 1, maintenant))
                .isInstanceOf(AccesRefuseException.class);
        assertThatThrownBy(() -> Prescription.transcrire(papier(null), pharmacien(2, 10L), 1, maintenant))
                .isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(() -> Prescription.transcrire(papier(ResultatVerification.NON_VERIFIABLE), pharmacien(2, 10L), 1,
                maintenant)).isInstanceOf(TransitionInterditeException.class);
        Ordonnance annulee = papier(ResultatVerification.CONFORME);
        annulee.changerStatut(patient, StatutOrdonnance.ANNULEE, null);
        assertThatThrownBy(() -> Prescription.transcrire(annulee, pharmacien(2, 10L), 1, maintenant))
                .isInstanceOf(TransitionInterditeException.class);
    }
}
