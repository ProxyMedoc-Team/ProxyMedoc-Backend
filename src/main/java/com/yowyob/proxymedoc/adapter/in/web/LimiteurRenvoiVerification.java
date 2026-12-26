package com.yowyob.proxymedoc.adapter.in.web;

import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Canal;
import com.yowyob.proxymedoc.domain.exception.TropDeDemandesException;

/**
 * Limite les (re)envois de vérification (POST /api/auth/verify/renvoyer, route publique) : chaque
 * SMS est facturé au projet. La documentation publique du Kernel n'annonce aucun quota sur ses
 * routes d'envoi, d'où cette limite propre au backend, vérifiée AVANT l'appel au Kernel :
 * <ul>
 *   <li>par destinataire (numéro ou email normalisé) : un envoi au plus toutes les
 *       {@code delai-min-secondes}, et {@code max-par-destinataire} par heure glissante ;</li>
 *   <li>par adresse IP : {@code max-par-ip} par heure glissante ;</li>
 *   <li>par compte connecté (jeton fourni) : {@code max-par-compte} par heure glissante.</li>
 * </ul>
 * Les compteurs sont en mémoire : ils valent pour une instance et repartent à zéro au redémarrage.
 * Derrière un proxy (Traefik en production), {@code proxy-de-confiance=true} fait lire l'IP du
 * client dans la dernière entrée de X-Forwarded-For, posée par le proxy ; sinon cet en-tête,
 * falsifiable par le client, est ignoré.
 */
@Component
public class LimiteurRenvoiVerification {

    static final Duration FENETRE = Duration.ofHours(1);
    private static final int PURGE_AU_DELA = 10_000;

    private final Clock horloge;
    private final long delaiMinSecondes;
    private final int maxParDestinataire;
    private final int maxParIp;
    private final int maxParCompte;
    private final boolean proxyDeConfiance;
    private final Map<String, Deque<Instant>> envois = new HashMap<>();

    @Autowired
    public LimiteurRenvoiVerification(
            @Value("${app.verification.renvoi.delai-min-secondes:60}") long delaiMinSecondes,
            @Value("${app.verification.renvoi.max-par-destinataire:5}") int maxParDestinataire,
            @Value("${app.verification.renvoi.max-par-ip:10}") int maxParIp,
            @Value("${app.verification.renvoi.max-par-compte:10}") int maxParCompte,
            @Value("${app.verification.renvoi.proxy-de-confiance:false}") boolean proxyDeConfiance) {
        this(Clock.systemUTC(), delaiMinSecondes, maxParDestinataire, maxParIp, maxParCompte, proxyDeConfiance);
    }

    LimiteurRenvoiVerification(Clock horloge, long delaiMinSecondes, int maxParDestinataire, int maxParIp,
                               int maxParCompte, boolean proxyDeConfiance) {
        this.horloge = horloge;
        this.delaiMinSecondes = delaiMinSecondes;
        this.maxParDestinataire = maxParDestinataire;
        this.maxParIp = maxParIp;
        this.maxParCompte = maxParCompte;
        this.proxyDeConfiance = proxyDeConfiance;
    }

    /**
     * Vérifie toutes les limites, puis compte l'envoi. Un refus ne compte pas : il ne prolonge pas
     * l'attente. {@code compte} est null pour un appel anonyme.
     */
    public synchronized void autoriser(Canal canal, String destinataire, String ip, String compte) {
        Instant maintenant = horloge.instant();
        if (envois.size() > PURGE_AU_DELA) {
            envois.values().removeIf(h -> { retirerExpires(h, maintenant); return h.isEmpty(); });
        }
        String cleDestinataire = "dest:" + canal + ":" + normaliser(canal, destinataire);
        Deque<Instant> parDestinataire = historique(cleDestinataire, maintenant);
        if (!parDestinataire.isEmpty()) {
            long ecoule = Duration.between(parDestinataire.peekLast(), maintenant).toSeconds();
            if (ecoule < delaiMinSecondes) {
                throw new TropDeDemandesException("Un code vient d'être envoyé. Patientez avant d'en redemander un.",
                        delaiMinSecondes - ecoule);
            }
        }
        verifierPlafond(parDestinataire, maxParDestinataire, maintenant, "Trop de demandes pour ce destinataire. Réessayez plus tard.");
        List<Deque<Instant>> aCompter = new ArrayList<>(List.of(parDestinataire));
        Deque<Instant> parIp = historique("ip:" + (ip == null ? "inconnue" : ip), maintenant);
        verifierPlafond(parIp, maxParIp, maintenant, "Trop de demandes depuis cette connexion. Réessayez plus tard.");
        aCompter.add(parIp);
        if (compte != null && !compte.isBlank()) {
            Deque<Instant> parCompte = historique("compte:" + compte, maintenant);
            verifierPlafond(parCompte, maxParCompte, maintenant, "Trop de demandes pour ce compte. Réessayez plus tard.");
            aCompter.add(parCompte);
        }
        aCompter.forEach(h -> h.addLast(maintenant));
    }

    /** IP du client : celle de la connexion, ou celle posée par le proxy de confiance. */
    public String ipCliente(ServerHttpRequest requete) {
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

    private void verifierPlafond(Deque<Instant> h, int plafond, Instant maintenant, String message) {
        if (h.size() >= plafond) {
            long attente = Duration.between(maintenant, h.peekFirst().plus(FENETRE)).toSeconds();
            throw new TropDeDemandesException(message, attente);
        }
    }

    private Deque<Instant> historique(String cle, Instant maintenant) {
        Deque<Instant> h = envois.computeIfAbsent(cle, k -> new ArrayDeque<>());
        retirerExpires(h, maintenant);
        return h;
    }

    private static void retirerExpires(Deque<Instant> h, Instant maintenant) {
        Instant limite = maintenant.minus(FENETRE);
        while (!h.isEmpty() && !h.peekFirst().isAfter(limite)) {
            h.removeFirst();
        }
    }

    /**
     * Même destinataire, même compteur : email en minuscules ; téléphone réduit à ses chiffres, un
     * numéro camerounais à 9 chiffres recevant l'indicatif 237 (« 6 99… », « +237 699… » et
     * « 237699… » sont le même numéro).
     */
    static String normaliser(Canal canal, String destinataire) {
        String v = destinataire == null ? "" : destinataire.trim().toLowerCase(Locale.ROOT);
        if (canal == Canal.EMAIL) {
            return v;
        }
        String chiffres = v.replaceAll("\\D", "");
        if (chiffres.startsWith("00")) {
            chiffres = chiffres.substring(2);
        }
        return chiffres.length() == 9 ? "237" + chiffres : chiffres;
    }
}
