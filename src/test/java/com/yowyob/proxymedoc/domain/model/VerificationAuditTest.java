package com.yowyob.proxymedoc.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VerificationAuditTest {

    @Test
    void uneChaineIntacteEstValideJusquALaTete() {
        List<EntreeJournalAudit> chaine = chaine(3);
        VerificationAudit v = verifier(chaine).avecTete(chaine.getLast().empreinte());
        assertThat(v.valide()).isTrue();
        assertThat(v.lignesVerifiees()).isEqualTo(3);
        assertThat(v.premiereRupture()).isNull();
    }

    @Test
    void unChampModifieEstDetecteSurSaLigne() {
        List<EntreeJournalAudit> chaine = chaine(3);
        EntreeJournalAudit e = chaine.get(1);
        EvenementAudit modifie = new EvenementAudit(e.evenement().id(), e.evenement().acteurId(), e.evenement().role(),
                null, null, e.evenement().objetType(), e.evenement().objetId(), e.evenement().action(),
                null, "ANNULEE", e.evenement().dateUtc(), e.evenement().correlationId());
        chaine.set(1, new EntreeJournalAudit(e.rang(), modifie, e.empreintePrecedente(), e.empreinte()));

        VerificationAudit v = verifier(chaine);
        assertThat(v.valide()).isFalse();
        assertThat(v.lignesVerifiees()).isEqualTo(1);
        assertThat(v.premiereRupture()).isEqualTo(new VerificationAudit.Rupture(2, "EMPREINTE_INVALIDE"));
    }

    @Test
    void uneLigneSupprimeeRompLeChainage() {
        List<EntreeJournalAudit> chaine = chaine(3);
        chaine.remove(1);
        assertThat(verifier(chaine).premiereRupture()).isEqualTo(new VerificationAudit.Rupture(3, "CHAINAGE_ROMPU"));
    }

    @Test
    void uneTeteQuiNeDesignePasLaDerniereLigneEstSignalee() {
        List<EntreeJournalAudit> chaine = chaine(2);
        VerificationAudit v = verifier(chaine).avecTete(VerificationAudit.ORIGINE);
        assertThat(v.valide()).isFalse();
        assertThat(v.premiereRupture().raison()).isEqualTo("TETE_INCOHERENTE");
    }

    private static VerificationAudit verifier(List<EntreeJournalAudit> chaine) {
        VerificationAudit v = VerificationAudit.depart();
        for (EntreeJournalAudit e : chaine) {
            v = v.suivante(e);
        }
        return v;
    }

    private static List<EntreeJournalAudit> chaine(int n) {
        List<EntreeJournalAudit> lignes = new ArrayList<>();
        String precedente = VerificationAudit.ORIGINE;
        for (int i = 1; i <= n; i++) {
            EvenementAudit e = new EvenementAudit(UUID.randomUUID(), "1", "PATIENT", null, null, "RESERVATION",
                    String.valueOf(i), "RESERVATION_CREEE", null, "EN_ATTENTE", Instant.now(), UUID.randomUUID().toString());
            String empreinte = EmpreinteAudit.calculer(e, precedente);
            lignes.add(new EntreeJournalAudit(i, e, precedente, empreinte));
            precedente = empreinte;
        }
        return lignes;
    }
}
