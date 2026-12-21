package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.service.CalculOuverture;

class HorairesTest {

    /** Lundi 14 décembre 2026. */
    private static final LocalDate LUNDI = LocalDate.of(2026, 12, 14);

    private static PlageHoraire plage(int jour, int de, int a) {
        return PlageHoraire.de(10L, jour, LocalTime.of(de, 0), LocalTime.of(a, 0));
    }

    private static Garde gardeValidee(LocalDateTime debut, LocalDateTime fin) {
        Garde g = Garde.demander(10L, debut, fin, 2L, debut.minusDays(1));
        g.setStatut(StatutGarde.VALIDEE);
        return g;
    }

    @Test
    void lEtatSuitLaSemaineAvecPlusieursPlagesParJour() {
        List<PlageHoraire> semaine = List.of(plage(1, 8, 12), plage(1, 14, 20));
        assertThat(CalculOuverture.etat(LUNDI.atTime(9, 0), semaine, null, List.of())).isEqualTo(EtatOuverture.OUVERTE);
        assertThat(CalculOuverture.etat(LUNDI.atTime(13, 0), semaine, null, List.of())).isEqualTo(EtatOuverture.FERMEE);
        assertThat(CalculOuverture.etat(LUNDI.atTime(20, 0), semaine, null, List.of())).isEqualTo(EtatOuverture.OUVERTE);
        assertThat(CalculOuverture.etat(LUNDI.plusDays(1).atTime(9, 0), semaine, null, List.of())).isEqualTo(EtatOuverture.FERMEE);
        assertThat(CalculOuverture.etat(LUNDI.atTime(9, 0), List.of(), null, List.of())).isEqualTo(EtatOuverture.INCONNU);
    }

    @Test
    void lExceptionDuJourPrimeSurLaSemaineEtLaGardeSurTout() {
        List<PlageHoraire> semaine = List.of(plage(1, 8, 20));
        HoraireException ferie = HoraireException.de(10L, LUNDI, true, null, null, "Férié");
        assertThat(CalculOuverture.etat(LUNDI.atTime(9, 0), semaine, ferie, List.of())).isEqualTo(EtatOuverture.FERMEE);
        HoraireException courte = HoraireException.de(10L, LUNDI, false, LocalTime.of(10, 0), LocalTime.of(12, 0), null);
        assertThat(CalculOuverture.etat(LUNDI.atTime(9, 0), semaine, courte, List.of())).isEqualTo(EtatOuverture.FERMEE);
        assertThat(CalculOuverture.etat(LUNDI.atTime(11, 0), semaine, courte, List.of())).isEqualTo(EtatOuverture.OUVERTE);
        Garde nuit = gardeValidee(LUNDI.atTime(20, 0), LUNDI.plusDays(1).atTime(8, 0));
        assertThat(CalculOuverture.etat(LUNDI.atTime(23, 0), semaine, ferie, List.of(nuit))).isEqualTo(EtatOuverture.DE_GARDE);
        assertThat(CalculOuverture.etat(LUNDI.plusDays(1).atTime(8, 0), List.of(), null, List.of(nuit)))
                .isEqualTo(EtatOuverture.INCONNU);
    }

    @Test
    void uneGardeNonValideeNeComptePas() {
        Garde demandee = Garde.demander(10L, LUNDI.atTime(20, 0), LUNDI.plusDays(1).atTime(8, 0), 2L, LUNDI.atTime(8, 0));
        assertThat(demandee.getStatut()).isEqualTo(StatutGarde.EN_ATTENTE);
        assertThat(CalculOuverture.etat(LUNDI.atTime(23, 0), List.of(plage(1, 8, 20)), null, List.of(demandee)))
                .isEqualTo(EtatOuverture.FERMEE);
    }

    @Test
    void laSemaineEstValidee() {
        PlageHoraire.verifierSemaine(List.of(plage(1, 8, 12), plage(1, 14, 20), plage(7, 0, 23)));
        assertThatThrownBy(() -> PlageHoraire.verifierSemaine(List.of(plage(1, 8, 12), plage(1, 12, 20))))
                .hasMessageContaining("chevauchent");
        assertThatThrownBy(() -> PlageHoraire.verifierSemaine(List.of(plage(8, 8, 12)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PlageHoraire.verifierSemaine(List.of(plage(2, 20, 8)))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HoraireException.de(10L, LUNDI, false, null, null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void uneGardeEstBorneeEtSonCycleDeVieControle() {
        LocalDateTime maintenant = LUNDI.atTime(12, 0);
        assertThatThrownBy(() -> Garde.demander(10L, maintenant.plusHours(2), maintenant.plusHours(1), 2L, maintenant))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Garde.demander(10L, maintenant, maintenant.plusDays(8), 2L, maintenant))
                .hasMessageContaining("7 jours");
        assertThatThrownBy(() -> Garde.demander(10L, maintenant.minusDays(2), maintenant.minusDays(1), 2L, maintenant))
                .hasMessageContaining("passée");
        Garde g = gardeValidee(maintenant.plusHours(1), maintenant.plusHours(10));
        g.verifierAnnulable(maintenant);
        assertThatThrownBy(() -> g.verifierAnnulable(maintenant.plusDays(1))).isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(g::verifierEnAttente).isInstanceOf(TransitionInterditeException.class);
        assertThatThrownBy(() -> Garde.verifierMotif(" ")).hasMessageContaining("motif");
    }
}
