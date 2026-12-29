package com.yowyob.proxymedoc.domain.model;

import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/** Un médicament dans une réservation, avec sa quantité réservée et délivrée. */
public class LigneReservation {

    private Long id;
    private Long reservationId;
    private Long medicamentId;
    /** Null si la réservation est sans ordonnance. */
    private Long lignePrescriptionId;
    private int quantite;
    private int quantiteDelivree;
    /** Prix en XAF au moment de la réservation. */
    private Integer prixUnitaire;

    public static LigneReservation creer(Long medicamentId, int quantite, Integer prixUnitaire,
                                         Long lignePrescriptionId) {
        if (medicamentId == null) {
            throw new IllegalArgumentException("Le médicament est requis");
        }
        if (quantite < 1 || quantite > Reservation.QUANTITE_MAX) {
            throw new IllegalArgumentException(
                    "La quantité doit être comprise entre 1 et " + Reservation.QUANTITE_MAX);
        }
        LigneReservation l = new LigneReservation();
        l.medicamentId = medicamentId;
        l.quantite = quantite;
        l.prixUnitaire = prixUnitaire;
        l.lignePrescriptionId = lignePrescriptionId;
        return l;
    }

    /** Un seul retrait ; une délivrance partielle est permise. */
    public void delivrer(int q) {
        if (quantiteDelivree > 0) {
            throw new TransitionInterditeException("Cette ligne a déjà été délivrée");
        }
        if (q < 1 || q > quantite) {
            throw new IllegalArgumentException("La quantité délivrée doit être comprise entre 1 et " + quantite);
        }
        quantiteDelivree = q;
    }

    private String uniteVente;

    public String getUniteVente() { return uniteVente; }
    public void setUniteVente(String uniteVente) { this.uniteVente = uniteVente; }
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getReservationId() { return reservationId; }
    public void setReservationId(Long reservationId) { this.reservationId = reservationId; }
    public Long getMedicamentId() { return medicamentId; }
    public void setMedicamentId(Long medicamentId) { this.medicamentId = medicamentId; }
    public Long getLignePrescriptionId() { return lignePrescriptionId; }
    public void setLignePrescriptionId(Long id) { this.lignePrescriptionId = id; }
    public int getQuantite() { return quantite; }
    public void setQuantite(int quantite) { this.quantite = quantite; }
    public int getQuantiteDelivree() { return quantiteDelivree; }
    public void setQuantiteDelivree(int q) { this.quantiteDelivree = q; }
    public Integer getPrixUnitaire() { return prixUnitaire; }
    public void setPrixUnitaire(Integer prixUnitaire) { this.prixUnitaire = prixUnitaire; }
}
