package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/**
 * Notification affichée dans la cloche de l'application.
 */
public class Notification {

    private Long id;
    private Long destinataireId;
    private TypeNotification type;
    private String message;
    private LocalDateTime dateEnvoi;
    private Boolean estLue;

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
}
