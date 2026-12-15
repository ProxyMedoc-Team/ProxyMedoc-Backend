package com.yowyob.proxymedoc.domain.model;

/** Fichier reçu d'un utilisateur (photo, ordonnance, document légal), indépendant du transport HTTP. */
public record FichierEnvoye(String nomOriginal, byte[] contenu) {

    public boolean estVide() {
        return contenu == null || contenu.length == 0;
    }
}
