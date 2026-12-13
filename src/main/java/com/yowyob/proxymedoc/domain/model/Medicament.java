package com.yowyob.proxymedoc.domain.model;

/**
 * Médicament du catalogue d'une pharmacie : chaque pharmacie gère son propre catalogue, la même
 * dénomination peut donc exister dans plusieurs pharmacies (avec des prix différents).
 */
public class Medicament {

    private Long id;
    /** Pharmacie propriétaire. */
    private Long pharmacieId;
    private String denomination;
    private String categorie;
    private String description;
    private String formeGalenique;
    private String dosage;
    private Boolean exigeOrdonnance;
    private String imageUrl;
    private String noticeUrl;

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

    public String getDenomination() {
        return denomination;
    }

    public void setDenomination(String denomination) {
        this.denomination = denomination;
    }

    public String getCategorie() {
        return categorie;
    }

    public void setCategorie(String categorie) {
        this.categorie = categorie;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getFormeGalenique() {
        return formeGalenique;
    }

    public void setFormeGalenique(String formeGalenique) {
        this.formeGalenique = formeGalenique;
    }

    public String getDosage() {
        return dosage;
    }

    public void setDosage(String dosage) {
        this.dosage = dosage;
    }

    public Boolean getExigeOrdonnance() {
        return exigeOrdonnance;
    }

    public void setExigeOrdonnance(Boolean exigeOrdonnance) {
        this.exigeOrdonnance = exigeOrdonnance;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public void setImageUrl(String imageUrl) {
        this.imageUrl = imageUrl;
    }

    public String getNoticeUrl() {
        return noticeUrl;
    }

    public void setNoticeUrl(String noticeUrl) {
        this.noticeUrl = noticeUrl;
    }
}
