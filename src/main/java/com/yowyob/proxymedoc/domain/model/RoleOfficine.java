package com.yowyob.proxymedoc.domain.model;

import java.util.Locale;

/**
 * Bloc 1 — IDN-06 : rôle d'un membre dans une officine (D11).
 * <ul>
 *   <li>{@code TITULAIRE} : valide les ordonnances, délivre, gère le profil, les horaires et le personnel ;</li>
 *   <li>{@code PREPARATEUR} : prépare les réservations, met à jour les offres et le stock.</li>
 * </ul>
 */
public enum RoleOfficine {
    TITULAIRE,
    PREPARATEUR;

    /** « preparateur », « PRÉPARATEUR »… ; null ou vide → PREPARATEUR ; sinon 400. */
    public static RoleOfficine lire(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return PREPARATEUR;
        }
        String v = valeur.trim().toUpperCase(Locale.ROOT).replace('É', 'E');
        for (RoleOfficine r : values()) {
            if (r.name().equals(v)) {
                return r;
            }
        }
        throw new IllegalArgumentException("Rôle inconnu : TITULAIRE ou PREPARATEUR");
    }
}
