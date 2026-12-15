package com.yowyob.proxymedoc.domain.model;

/**
 * Informations qu'un pharmacien peut modifier sur sa pharmacie. null = inchangé ; texte vide =
 * effacé (sauf le nom, obligatoire). Les limites de taille sont vérifiées à l'entrée de l'API.
 */
public record InfosPharmacie(
        String nom,
        String rue,
        String quartier,
        String ville,
        String pointRepere,
        String adresse,
        String telephone,
        String contact,
        String numeroLicence,
        String horaires,
        Double latitude,
        Double longitude,
        Boolean estDeGarde) {
}
