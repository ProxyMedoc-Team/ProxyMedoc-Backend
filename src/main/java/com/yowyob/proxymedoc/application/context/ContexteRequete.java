package com.yowyob.proxymedoc.application.context;

/**
 * Clés Reactor du contexte de requête utilisé par l'audit (AUD-01) : adresse IP du client et
 * application cliente. Posées par le filtre web, lues à l'écriture du journal ; absentes pour les
 * tâches planifiées.
 */
public final class ContexteRequete {

    public static final String IP_KEY = ContexteRequete.class.getName() + ".ip";
    public static final String APPLICATION_KEY = ContexteRequete.class.getName() + ".application";

    private ContexteRequete() {
    }
}
