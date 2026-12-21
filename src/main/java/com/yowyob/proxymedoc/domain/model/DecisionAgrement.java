package com.yowyob.proxymedoc.domain.model;

import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * PHA-02 : décisions de l'administrateur sur l'agrément d'une officine.
 *
 * <pre>
 *   EN_ATTENTE ──valider──► VALIDEE ──suspendre (motif)──► SUSPENDUE ──rouvrir──► VALIDEE
 *        └──rejeter (motif)──► REJETEE (définitif : l'officine refait une demande)
 * </pre>
 *
 * Une officine non validée ou suspendue n'apparaît dans aucune recherche et ne reçoit ni
 * réservation, ni ordonnance, ni partage.
 */
public enum DecisionAgrement {

    VALIDER(StatutPharmacie.EN_ATTENTE, StatutPharmacie.VALIDEE, false),
    REJETER(StatutPharmacie.EN_ATTENTE, StatutPharmacie.REJETEE, true),
    SUSPENDRE(StatutPharmacie.VALIDEE, StatutPharmacie.SUSPENDUE, true),
    ROUVRIR(StatutPharmacie.SUSPENDUE, StatutPharmacie.VALIDEE, false);

    public static final int MOTIF_MAX = 255;

    private final StatutPharmacie depuis;
    private final StatutPharmacie vers;
    private final boolean motifRequis;

    DecisionAgrement(StatutPharmacie depuis, StatutPharmacie vers, boolean motifRequis) {
        this.depuis = depuis;
        this.vers = vers;
        this.motifRequis = motifRequis;
    }

    public StatutPharmacie depuis() {
        return depuis;
    }

    public StatutPharmacie vers() {
        return vers;
    }

    public boolean motifRequis() {
        return motifRequis;
    }

    /** 409 si l'officine n'est pas dans le statut de départ de cette décision. */
    public void verifierDepuis(StatutPharmacie actuel) {
        if (actuel != depuis) {
            throw new TransitionInterditeException("Impossible de " + verbe() + " une officine au statut "
                    + (actuel == null ? "inconnu" : actuel.name()));
        }
    }

    /**
     * Motif nettoyé ; obligatoire pour un rejet ou une suspension (le titulaire doit savoir pourquoi).
     *
     * @param exiger faux pour l'ancienne route PATCH /status, dont l'interface n'envoie pas de motif
     */
    public String verifierMotif(String motif, boolean exiger) {
        String m = motif == null ? "" : motif.trim();
        if (m.isEmpty()) {
            if (motifRequis && exiger) {
                throw new IllegalArgumentException("Le motif est requis pour " + verbe() + " une officine");
            }
            return null;
        }
        if (m.length() > MOTIF_MAX) {
            throw new IllegalArgumentException("Le motif ne doit pas dépasser " + MOTIF_MAX + " caractères");
        }
        return m;
    }

    /**
     * Ancienne route : on déduit la décision du statut demandé et du statut actuel (VALIDEE vaut
     * « valider » depuis EN_ATTENTE et « rouvrir » depuis SUSPENDUE).
     */
    public static DecisionAgrement pourStatut(StatutPharmacie actuel, StatutPharmacie cible) {
        for (DecisionAgrement d : values()) {
            if (d.vers == cible && d.depuis == actuel) {
                return d;
            }
        }
        throw new TransitionInterditeException("Passage de " + (actuel == null ? "inconnu" : actuel.name())
                + " à " + cible.name() + " impossible");
    }

    private String verbe() {
        return switch (this) {
            case VALIDER -> "valider";
            case REJETER -> "rejeter";
            case SUSPENDRE -> "suspendre";
            case ROUVRIR -> "rouvrir";
        };
    }
}
