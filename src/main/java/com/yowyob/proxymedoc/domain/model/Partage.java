package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * Transmission d'une prescription à une officine, décidée par le patient (PAR-01). Au plus un
 * partage ACTIF par prescription (invariant I5, garanti en base) : l'officine ne voit que cette
 * ordonnance, et seulement tant que le partage est actif.
 * <pre>
 *   ACTIF ──(patient : révocation ou transfert)──► REVOQUE
 *   ACTIF ──(expiration, annulation, délivrance totale)──► TERMINE
 * </pre>
 */
public class Partage {

    private Long id;
    private UUID prescriptionId;
    private Long pharmacieId;
    private StatutPartage statut;
    private LocalDateTime dateDebut;
    private LocalDateTime dateFin;
    private Long version;

    public static Partage ouvrir(UUID prescriptionId, Long pharmacieId, LocalDateTime maintenant) {
        Partage p = new Partage();
        p.prescriptionId = prescriptionId;
        p.pharmacieId = pharmacieId;
        p.statut = StatutPartage.ACTIF;
        p.dateDebut = maintenant;
        return p;
    }

    public boolean estActif() {
        return statut == StatutPartage.ACTIF;
    }

    public void revoquer(LocalDateTime maintenant) {
        fermer(StatutPartage.REVOQUE, maintenant);
    }

    public void terminer(LocalDateTime maintenant) {
        fermer(StatutPartage.TERMINE, maintenant);
    }

    private void fermer(StatutPartage nouveau, LocalDateTime maintenant) {
        if (!estActif()) {
            throw new TransitionInterditeException("Ce partage n'est plus actif");
        }
        statut = nouveau;
        dateFin = maintenant;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UUID getPrescriptionId() {
        return prescriptionId;
    }

    public void setPrescriptionId(UUID prescriptionId) {
        this.prescriptionId = prescriptionId;
    }

    public Long getPharmacieId() {
        return pharmacieId;
    }

    public void setPharmacieId(Long pharmacieId) {
        this.pharmacieId = pharmacieId;
    }

    public StatutPartage getStatut() {
        return statut;
    }

    public void setStatut(StatutPartage statut) {
        this.statut = statut;
    }

    public LocalDateTime getDateDebut() {
        return dateDebut;
    }

    public void setDateDebut(LocalDateTime dateDebut) {
        this.dateDebut = dateDebut;
    }

    public LocalDateTime getDateFin() {
        return dateFin;
    }

    public void setDateFin(LocalDateTime dateFin) {
        this.dateFin = dateFin;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
