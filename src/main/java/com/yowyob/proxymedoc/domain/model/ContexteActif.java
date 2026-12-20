package com.yowyob.proxymedoc.domain.model;

/**
 * Bloc 1 — IDN-08 : espace dans lequel le compte agit. Une même personne peut être patiente et
 * préparatrice : les droits dépendent du contexte choisi, pas de la personne (R071).
 * Stocké sous la forme {@code PATIENT} ou {@code OFFICINE:<id>} ; null = contexte par défaut du compte.
 */
public record ContexteActif(Long pharmacieId) {

    public static final ContexteActif PATIENT = new ContexteActif(null);
    private static final String PREFIXE = "OFFICINE:";

    public static ContexteActif officine(Long pharmacieId) {
        return new ContexteActif(java.util.Objects.requireNonNull(pharmacieId));
    }

    public boolean estPatient() {
        return pharmacieId == null;
    }

    /** null ou valeur illisible → null (contexte par défaut). */
    public static ContexteActif lire(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        if ("PATIENT".equals(valeur)) {
            return PATIENT;
        }
        if (valeur.startsWith(PREFIXE)) {
            try {
                return officine(Long.valueOf(valeur.substring(PREFIXE.length())));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    public String valeur() {
        return estPatient() ? "PATIENT" : PREFIXE + pharmacieId;
    }
}
