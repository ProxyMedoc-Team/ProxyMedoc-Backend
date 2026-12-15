package com.yowyob.proxymedoc.application.port.out;

import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import reactor.core.publisher.Mono;

/**
 * Stockage des fichiers envoyés. Implémentation actuelle : disque local (./uploads). Le core FILE
 * du Kernel pourra la remplacer une fois la clé Kernel validée.
 */
public interface StockageFichiersPort {

    /** Fichier relu depuis le stockage. */
    record FichierStocke(byte[] contenu, String contentType) {
    }

    /**
     * Vérifie le type (extension et signature binaire) puis stocke le fichier.
     *
     * @return la référence à conserver (ex. /uploads/pharmacies/images/xxx.png)
     * @throws IllegalArgumentException (dans le Mono) si le fichier est vide ou d'un type refusé
     */
    Mono<String> stocker(FichierEnvoye fichier, String zone, String dossier, TypeFichier type);

    /** Relit un fichier stocké ; vide s'il n'existe pas. */
    Mono<FichierStocke> lire(String reference);
}
