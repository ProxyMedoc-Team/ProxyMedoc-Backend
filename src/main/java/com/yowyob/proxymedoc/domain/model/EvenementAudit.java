package com.yowyob.proxymedoc.domain.model;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Métadonnées strictement bornées d'un événement d'audit. Aucun champ libre ni contenu métier.
 */
public record EvenementAudit(
        UUID id,
        String acteurId,
        String role,
        String contexteType,
        String contexteId,
        String objetType,
        String objetId,
        String action,
        String ancienStatut,
        String nouveauStatut,
        Instant dateUtc,
        String correlationId) {

    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9._:-]{0,59}");
    private static final Pattern IDENTIFIANT_OPAQUE = Pattern.compile(
            "(?:[0-9]{1,20}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})");
    private static final Pattern CORRELATION_ID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    public EvenementAudit {
        if (id == null || dateUtc == null) {
            throw new IllegalArgumentException("Un identifiant d'événement et une date UTC sont requis");
        }
        acteurId = opaque("acteurId", acteurId, false);
        role = code("role", role, false);
        contexteType = code("contexteType", contexteType, true);
        contexteId = opaque("contexteId", contexteId, true);
        if ((contexteType == null) != (contexteId == null)) {
            throw new IllegalArgumentException("Le type et l'identifiant du contexte doivent être fournis ensemble");
        }
        objetType = code("objetType", objetType, false);
        objetId = opaque("objetId", objetId, false);
        action = code("action", action, false);
        ancienStatut = code("ancienStatut", ancienStatut, true);
        nouveauStatut = code("nouveauStatut", nouveauStatut, true);
        if (correlationId != null && !CORRELATION_ID.matcher(correlationId).matches()) {
            throw new IllegalArgumentException("Le correlationId doit être un UUID");
        }
        if (correlationId != null) {
            correlationId = UUID.fromString(correlationId).toString();
        }
    }

    public EvenementAudit avecCorrelationId(String valeur) {
        return new EvenementAudit(id, acteurId, role, contexteType, contexteId, objetType, objetId, action,
                ancienStatut, nouveauStatut, dateUtc, valeur);
    }

    public EvenementAudit avecDateUtc(Instant valeur) {
        return new EvenementAudit(id, acteurId, role, contexteType, contexteId, objetType, objetId, action,
                ancienStatut, nouveauStatut, valeur, correlationId);
    }

    private static String code(String champ, String valeur, boolean optionnel) {
        if (valeur == null && optionnel) {
            return null;
        }
        if (valeur == null || !CODE.matcher(valeur).matches()) {
            throw new IllegalArgumentException(champ + " doit être un code enum en majuscules");
        }
        return valeur;
    }

    private static String opaque(String champ, String valeur, boolean optionnel) {
        if (valeur == null && optionnel) {
            return null;
        }
        if (valeur == null || !IDENTIFIANT_OPAQUE.matcher(valeur).matches()) {
            throw new IllegalArgumentException(champ + " doit être un identifiant numérique ou UUID opaque");
        }
        return valeur;
    }
}
