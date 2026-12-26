package com.yowyob.proxymedoc.domain.model.evenement;

import com.yowyob.proxymedoc.domain.model.TypeNotification;

/** Une notification à envoyer pour un événement : qui, quelle catégorie, quel texte (neutre). */
public record NotificationPrevue(Cible cible, TypeNotification type, String message) {
}
