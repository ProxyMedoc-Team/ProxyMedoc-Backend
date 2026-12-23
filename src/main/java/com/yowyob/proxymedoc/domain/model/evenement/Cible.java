package com.yowyob.proxymedoc.domain.model.evenement;

/** Destinataire logique d'une notification, résolu en comptes au moment de l'envoi. */
public sealed interface Cible {

    /** Un compte précis (patient, prescripteur, membre, demandeur). */
    record Compte(Long utilisateurId) implements Cible {
    }

    /** Le titulaire et le personnel actif de cette officine, et elle seule (STK-03, IDN-06). */
    record Officine(Long pharmacieId) implements Cible {
    }

    /** Tous les administrateurs de la plateforme. */
    record Admins() implements Cible {
    }
}
