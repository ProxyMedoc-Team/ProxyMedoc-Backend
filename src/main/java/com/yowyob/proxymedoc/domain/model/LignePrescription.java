package com.yowyob.proxymedoc.domain.model;

import java.util.UUID;

/**
 * Ligne d'une prescription : un produit du référentiel, sa posologie et la quantité prescrite.
 *
 * <p>Suivi des quantités (ORD-07) : {@code engagee} = réservée dans une officine, {@code delivree}
 * = remise au patient. Invariant I2, garanti en base : {@code engagee + delivree ≤ prescrite},
 * même quand plusieurs officines servent la même ordonnance.
 */
public class LignePrescription {

    public static final int QUANTITE_MAX = 999;

    private Long id;
    private UUID prescriptionId;
    /** Position dans l'ordonnance (1, 2, 3…). */
    private Integer ordre;
    private Long referentielId;
    /** Copie du référentiel au moment de la rédaction : l'ordonnance émise ne change plus. */
    private String denomination;
    private String forme;
    private String dosage;
    private String posologie;
    private String duree;
    private Integer quantitePrescrite;
    /** Unité de délivrance (boîte, flacon, comprimé…). */
    private String unite;
    private Integer quantiteEngagee;
    private Integer quantiteDelivree;

    public static LignePrescription creer(UUID prescriptionId, int ordre, ProduitReference produit, String posologie,
                                          String duree, Integer quantite, String unite) {
        if (produit == null) {
            throw new IllegalArgumentException("Médicament introuvable dans le référentiel (ligne " + ordre + ")");
        }
        if (posologie == null || posologie.isBlank() || posologie.length() > 500) {
            throw new IllegalArgumentException("La posologie est requise (500 caractères au plus, ligne " + ordre + ")");
        }
        if (quantite == null || quantite < 1 || quantite > QUANTITE_MAX) {
            throw new IllegalArgumentException("La quantité doit être comprise entre 1 et " + QUANTITE_MAX
                    + " (ligne " + ordre + ")");
        }
        if (unite == null || unite.isBlank() || unite.length() > 30) {
            throw new IllegalArgumentException("L'unité de délivrance est requise (ligne " + ordre + ")");
        }
        if (duree != null && duree.length() > 100) {
            throw new IllegalArgumentException("La durée est trop longue (ligne " + ordre + ")");
        }
        LignePrescription l = new LignePrescription();
        l.prescriptionId = prescriptionId;
        l.ordre = ordre;
        l.referentielId = produit.id();
        l.denomination = produit.denomination();
        l.forme = produit.forme();
        l.dosage = produit.dosage();
        l.posologie = posologie.trim();
        l.duree = duree == null || duree.isBlank() ? null : duree.trim();
        l.quantitePrescrite = quantite;
        l.unite = unite.trim();
        l.quantiteEngagee = 0;
        l.quantiteDelivree = 0;
        return l;
    }

    /**
     * ORD-05 : recopie la ligne dans la version corrigée, sans les quantités engagées ou délivrées
     * (la nouvelle version repart de zéro).
     */
    public LignePrescription copierPour(UUID nouvellePrescriptionId) {
        LignePrescription l = new LignePrescription();
        l.prescriptionId = nouvellePrescriptionId;
        l.ordre = ordre;
        l.referentielId = referentielId;
        l.denomination = denomination;
        l.forme = forme;
        l.dosage = dosage;
        l.posologie = posologie;
        l.duree = duree;
        l.quantitePrescrite = quantitePrescrite;
        l.unite = unite;
        l.quantiteEngagee = 0;
        l.quantiteDelivree = 0;
        return l;
    }

    public int prescrite() {
        return quantitePrescrite == null ? 0 : quantitePrescrite;
    }

    public int engagee() {
        return quantiteEngagee == null ? 0 : quantiteEngagee;
    }

    public int delivree() {
        return quantiteDelivree == null ? 0 : quantiteDelivree;
    }

    /** Ce qui peut encore être réservé ou délivré : prescrit − engagé − délivré. */
    public int reliquat() {
        return Math.max(0, prescrite() - engagee() - delivree());
    }

    public boolean estTotalementDelivree() {
        return delivree() >= prescrite();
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

    public Integer getOrdre() {
        return ordre;
    }

    public void setOrdre(Integer ordre) {
        this.ordre = ordre;
    }

    public Long getReferentielId() {
        return referentielId;
    }

    public void setReferentielId(Long referentielId) {
        this.referentielId = referentielId;
    }

    public String getDenomination() {
        return denomination;
    }

    public void setDenomination(String denomination) {
        this.denomination = denomination;
    }

    public String getForme() {
        return forme;
    }

    public void setForme(String forme) {
        this.forme = forme;
    }

    public String getDosage() {
        return dosage;
    }

    public void setDosage(String dosage) {
        this.dosage = dosage;
    }

    public String getPosologie() {
        return posologie;
    }

    public void setPosologie(String posologie) {
        this.posologie = posologie;
    }

    public String getDuree() {
        return duree;
    }

    public void setDuree(String duree) {
        this.duree = duree;
    }

    public Integer getQuantitePrescrite() {
        return quantitePrescrite;
    }

    public void setQuantitePrescrite(Integer quantitePrescrite) {
        this.quantitePrescrite = quantitePrescrite;
    }

    public String getUnite() {
        return unite;
    }

    public void setUnite(String unite) {
        this.unite = unite;
    }

    public Integer getQuantiteEngagee() {
        return quantiteEngagee;
    }

    public void setQuantiteEngagee(Integer quantiteEngagee) {
        this.quantiteEngagee = quantiteEngagee;
    }

    public Integer getQuantiteDelivree() {
        return quantiteDelivree;
    }

    public void setQuantiteDelivree(Integer quantiteDelivree) {
        this.quantiteDelivree = quantiteDelivree;
    }
}
