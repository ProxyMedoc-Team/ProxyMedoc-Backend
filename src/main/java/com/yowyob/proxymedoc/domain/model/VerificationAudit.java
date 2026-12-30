package com.yowyob.proxymedoc.domain.model;

import java.util.Objects;

/**
 * AUD-02 : résultat de la vérification de la chaîne d'empreintes. Chaque ligne doit citer
 * l'empreinte de la précédente (la première cite {@link #ORIGINE}) et son empreinte doit être celle
 * recalculée à partir de ses champs ; la tête enregistrée doit être l'empreinte de la dernière ligne.
 */
public record VerificationAudit(boolean valide, long lignesVerifiees, Rupture premiereRupture, String derniereEmpreinte) {

    public static final String ORIGINE = "0".repeat(64);

    /** Première anomalie : rang de la ligne (0 pour la tête de chaîne) et nature. */
    public record Rupture(long rang, String raison) {
    }

    public static VerificationAudit depart() {
        return new VerificationAudit(true, 0, null, ORIGINE);
    }

    /** Vérifie la ligne suivante ; après une rupture, l'état n'évolue plus. */
    public VerificationAudit suivante(EntreeJournalAudit ligne) {
        if (!valide) {
            return this;
        }
        if (!Objects.equals(ligne.empreintePrecedente(), derniereEmpreinte)) {
            return rompue(ligne.rang(), "CHAINAGE_ROMPU");
        }
        String recalculee = EmpreinteAudit.calculer(ligne.evenement(), ligne.empreintePrecedente());
        if (!recalculee.equals(ligne.empreinte())) {
            return rompue(ligne.rang(), "EMPREINTE_INVALIDE");
        }
        return new VerificationAudit(true, lignesVerifiees + 1, null, ligne.empreinte());
    }

    /** Contrôle final : la tête enregistrée doit désigner la dernière ligne lue. */
    public VerificationAudit avecTete(String tete) {
        if (!valide || Objects.equals(tete, derniereEmpreinte)) {
            return this;
        }
        return rompue(0, "TETE_INCOHERENTE");
    }

    private VerificationAudit rompue(long rang, String raison) {
        return new VerificationAudit(false, lignesVerifiees, new Rupture(rang, raison), derniereEmpreinte);
    }
}
