package com.yowyob.proxymedoc.adapter.in.web;

import java.net.InetSocketAddress;
import org.springframework.http.server.reactive.ServerHttpRequest;

/**
 * IP du client : celle de la connexion ou, derrière un proxy de confiance (Traefik en production),
 * la dernière entrée de X-Forwarded-For, posée par ce proxy. Sans proxy de confiance, l'en-tête est
 * ignoré : un client pourrait y écrire n'importe quoi.
 */
public final class IpCliente {

    private IpCliente() {
    }

    public static String de(ServerHttpRequest requete, boolean proxyDeConfiance) {
        if (proxyDeConfiance) {
            String transmis = requete.getHeaders().getFirst("X-Forwarded-For");
            if (transmis != null && !transmis.isBlank()) {
                String[] parties = transmis.split(",");
                String derniere = parties[parties.length - 1].trim();
                if (!derniere.isEmpty()) {
                    return derniere;
                }
            }
        }
        InetSocketAddress adresse = requete.getRemoteAddress();
        return adresse == null || adresse.getAddress() == null ? null : adresse.getAddress().getHostAddress();
    }
}
