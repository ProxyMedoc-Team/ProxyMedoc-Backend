package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/**
 * Notification de la boîte de réception (NOT-02), quelle que soit sa source (Kernel ou table
 * locale).
 *
 * @param id identifiant chez la source : numérique en local, identifiant de livraison au Kernel
 */
public record NotificationRecue(String id, TypeNotification type, String message, LocalDateTime date, boolean lue) {
}
