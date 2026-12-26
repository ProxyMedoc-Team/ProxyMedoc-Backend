package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/**
 * Notification de la table locale (mode développement, sans Kernel). {@code cle} rend le dépôt
 * idempotent : événement + destinataire.
 */
public class Notification {

    private Long id;
    private Long destinataireId;
    private TypeNotification type;
    private String message;
    private LocalDateTime dateEnvoi;
    private Boolean estLue;
    private String cle;

    public static Notification pour(Long destinataireId, TypeNotification type, String message) {
        Notification n = new Notification();
        n.destinataireId = destinataireId;
        n.type = type;
        n.message = message;
        n.dateEnvoi = LocalDateTime.now();
        n.estLue = false;
        return n;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getDestinataireId() {
        return destinataireId;
    }

    public void setDestinataireId(Long destinataireId) {
        this.destinataireId = destinataireId;
    }

    public TypeNotification getType() {
        return type;
    }

    public void setType(TypeNotification type) {
        this.type = type;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public LocalDateTime getDateEnvoi() {
        return dateEnvoi;
    }

    public void setDateEnvoi(LocalDateTime dateEnvoi) {
        this.dateEnvoi = dateEnvoi;
    }

    public Boolean getEstLue() {
        return estLue;
    }

    public void setEstLue(Boolean estLue) {
        this.estLue = estLue;
    }

    public String getCle() {
        return cle;
    }

    public void setCle(String cle) {
        this.cle = cle;
    }
}
