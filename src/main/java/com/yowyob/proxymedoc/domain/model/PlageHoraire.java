package com.yowyob.proxymedoc.domain.model;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;

/**
 * PHA-04 : une plage d'ouverture hebdomadaire (jour 1 = lundi … 7 = dimanche). Plusieurs plages par
 * jour sont possibles (8h-12h30 puis 14h-20h). Une plage ne passe pas minuit : 24h/24 s'écrit
 * 00:00-23:59.
 */
public class PlageHoraire {

    public static final int PLAGES_MAX = 21;

    private Long id;
    private Long pharmacieId;
    private Integer jour;
    private LocalTime ouverture;
    private LocalTime fermeture;

    public static PlageHoraire de(Long pharmacieId, Integer jour, LocalTime ouverture, LocalTime fermeture) {
        PlageHoraire p = new PlageHoraire();
        p.pharmacieId = pharmacieId;
        p.jour = jour;
        p.ouverture = ouverture;
        p.fermeture = fermeture;
        return p;
    }

    /** Fermeture incluse : à 23:59 une officine ouverte jusqu'à 23:59 l'est encore. */
    public boolean contient(LocalTime heure) {
        return !heure.isBefore(ouverture) && !heure.isAfter(fermeture);
    }

    /** Valide une semaine complète : jours 1-7, fermeture après ouverture, pas de chevauchement. */
    public static void verifierSemaine(List<PlageHoraire> plages) {
        if (plages.size() > PLAGES_MAX) {
            throw new IllegalArgumentException("Au plus " + PLAGES_MAX + " plages horaires par semaine");
        }
        for (PlageHoraire p : plages) {
            if (p.jour == null || p.jour < 1 || p.jour > 7) {
                throw new IllegalArgumentException("Le jour doit être compris entre 1 (lundi) et 7 (dimanche)");
            }
            verifierHeures(p.ouverture, p.fermeture);
        }
        List<PlageHoraire> triees = plages.stream()
                .sorted(Comparator.comparing(PlageHoraire::getJour).thenComparing(PlageHoraire::getOuverture))
                .toList();
        for (int i = 1; i < triees.size(); i++) {
            PlageHoraire a = triees.get(i - 1);
            PlageHoraire b = triees.get(i);
            if (a.jour.equals(b.jour) && !b.ouverture.isAfter(a.fermeture)) {
                throw new IllegalArgumentException("Plages qui se chevauchent le jour " + a.jour);
            }
        }
    }

    public static void verifierHeures(LocalTime ouverture, LocalTime fermeture) {
        if (ouverture == null || fermeture == null) {
            throw new IllegalArgumentException("Les heures d'ouverture et de fermeture sont requises (HH:mm)");
        }
        if (!fermeture.isAfter(ouverture)) {
            throw new IllegalArgumentException("La fermeture doit suivre l'ouverture (une plage ne passe pas minuit)");
        }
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

    public Integer getJour() {
        return jour;
    }

    public void setJour(Integer jour) {
        this.jour = jour;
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
}
