package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** RES-01 : ce que le patient demande. prescriptionId est null sans ordonnance. */
public record DemandeReservation(Long pharmacieId, List<Ligne> lignes, LocalDate dateLimite,
                                 UUID prescriptionId) {

    public static final int QUANTITE_MAX_PAR_MEDICAMENT = 3;

    public record Ligne(Long medicamentId, int quantite, Long lignePrescriptionId) {
    }

    public void verifier(LocalDate aujourdHui) {
        if (pharmacieId == null) {
            throw new IllegalArgumentException("La pharmacie est requise");
        }

        if (lignes == null || lignes.isEmpty()) {
            throw new IllegalArgumentException("Au moins un médicament est requis");
        }

        var vus = new HashSet<Long>();

        for (Ligne l : lignes) {
            if (l == null || l.medicamentId() == null) {
                throw new IllegalArgumentException("Le médicament est requis");
            }

            if (!vus.add(l.medicamentId())) {
                throw new IllegalArgumentException("Un médicament ne doit apparaître qu'une fois");
            }

            if (l.quantite() < 1 || l.quantite() > QUANTITE_MAX_PAR_MEDICAMENT) {
                throw new IllegalArgumentException(
                        "La quantité doit être comprise entre 1 et "
                                + QUANTITE_MAX_PAR_MEDICAMENT + " boîtes par médicament");
            }
        }

        if (dateLimite == null || dateLimite.isBefore(aujourdHui)
                || dateLimite.isAfter(aujourdHui.plusDays(Reservation.DUREE_MAX_JOURS))) {
            throw new IllegalArgumentException("La date limite doit être comprise entre aujourd'hui et "
                    + Reservation.DUREE_MAX_JOURS + " jours");
        }
    }
}
