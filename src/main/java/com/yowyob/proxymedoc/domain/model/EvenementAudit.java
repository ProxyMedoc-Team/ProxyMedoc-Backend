package com.yowyob.proxymedoc.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
        String correlationId,
        String ip,
        String application) {

    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9._:-]{0,59}");
    private static final Pattern IDENTIFIANT_OPAQUE = Pattern.compile(
            "(?:[0-9]{1,20}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})");
    /** Adresse IPv4 ou IPv6 littérale (chiffres, lettres a-f, points, deux-points), sans nom d'hôte. */
    private static final Pattern IP = Pattern.compile("[0-9a-fA-F.:]{2,45}");
    /** Nom technique d'application cliente : minuscules, chiffres, point, tiret, souligné. */
    private static final Pattern APPLICATION = Pattern.compile("[a-z0-9][a-z0-9._-]{0,59}");
    private static final Pattern CORRELATION_ID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    public EvenementAudit {
        if (id == null || dateUtc == null) {
            throw new IllegalArgumentException("Un identifiant d'événement et une date UTC sont requis");
        }
        // PostgreSQL garde la microseconde : l'empreinte doit porter exactement la date relue (AUD-02).
        dateUtc = dateUtc.truncatedTo(ChronoUnit.MICROS);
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
        if (ip != null && !IP.matcher(ip).matches()) {
            throw new IllegalArgumentException("L'adresse IP doit être une adresse littérale");
        }
        if (application != null && !APPLICATION.matcher(application).matches()) {
            throw new IllegalArgumentException("L'application doit être un nom technique en minuscules");
        }
    }

    /** Événement sans contexte de requête : correlationId, IP et application seront complétés à l'écriture. */
    public EvenementAudit(UUID id, String acteurId, String role, String contexteType, String contexteId,
                          String objetType, String objetId, String action, String ancienStatut,
                          String nouveauStatut, Instant dateUtc, String correlationId) {
        this(id, acteurId, role, contexteType, contexteId, objetType, objetId, action, ancienStatut,
                nouveauStatut, dateUtc, correlationId, null, null);
    }

    /** Complète les champs de contexte absents, sans écraser ceux déjà fournis. */
    public EvenementAudit avecContexte(String correlation, String adresseIp, String nomApplication) {
        return new EvenementAudit(id, acteurId, role, contexteType, contexteId, objetType, objetId, action,
                ancienStatut, nouveauStatut, dateUtc,
                correlationId != null ? correlationId : correlation,
                ip != null ? ip : adresseIp,
                application != null ? application : nomApplication);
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
