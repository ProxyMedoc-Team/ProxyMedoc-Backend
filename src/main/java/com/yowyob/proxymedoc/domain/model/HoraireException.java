package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.time.LocalTime;

/** PHA-04 : un jour particulier (férié, inventaire…) : fermé, ou ouvert avec des heures propres. */
public class HoraireException {

    public static final int LIBELLE_MAX = 100;

    private Long id;
    private Long pharmacieId;
    private LocalDate dateJour;
    private Boolean fermee;
    private LocalTime ouverture;
    private LocalTime fermeture;
    private String libelle;

    public static HoraireException de(Long pharmacieId, LocalDate date, boolean fermee, LocalTime ouverture,
                                      LocalTime fermeture, String libelle) {
        if (date == null) {
            throw new IllegalArgumentException("La date est requise (AAAA-MM-JJ)");
        }
        if (!fermee) {
            PlageHoraire.verifierHeures(ouverture, fermeture);
        }
        String l = libelle == null ? null : libelle.trim();
        if (l != null && l.length() > LIBELLE_MAX) {
            throw new IllegalArgumentException("Le libellé ne doit pas dépasser " + LIBELLE_MAX + " caractères");
        }
        HoraireException e = new HoraireException();
        e.pharmacieId = pharmacieId;
        e.dateJour = date;
        e.fermee = fermee;
        e.ouverture = fermee ? null : ouverture;
        e.fermeture = fermee ? null : fermeture;
        e.libelle = l == null || l.isEmpty() ? null : l;
        return e;
    }

    public boolean estFermee() {
        return Boolean.TRUE.equals(fermee);
    }

    public boolean contient(LocalTime heure) {
        return !estFermee() && !heure.isBefore(ouverture) && !heure.isAfter(fermeture);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getPharmacieId() {
        return pharmacieId;
    }

    public void setPharmacieId(Long pharmacieId) {
        this.pharmacieId = pharmacieId;
    }

    public LocalDate getDateJour() {
        return dateJour;
    }

    public void setDateJour(LocalDate dateJour) {
        this.dateJour = dateJour;
    }

    public Boolean getFermee() {
        return fermee;
    }

    public void setFermee(Boolean fermee) {
        this.fermee = fermee;
    }

    public LocalTime getOuverture() {
        return ouverture;
    }

    public void setOuverture(LocalTime ouverture) {
        this.ouverture = ouverture;
    }

    public LocalTime getFermeture() {
        return fermeture;
    }

    public void setFermeture(LocalTime fermeture) {
        this.fermeture = fermeture;
    }

    public String getLibelle() {
        return libelle;
    }

    public void setLibelle(String libelle) {
        this.libelle = libelle;
    }
}
