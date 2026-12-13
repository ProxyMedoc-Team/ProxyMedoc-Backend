package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;

/**
 * Stock et prix d'un médicament dans une pharmacie.
 */
public class Stock {

    private Long id;
    private Long medicamentId;
    private Long pharmacieId;
    private Integer quantiteDisponible;
    /** En dessous de cette quantité, la pharmacie est prévenue (« stock bas »). */
    private Integer seuilAlerte;
    private Double prixUnitaire;
    private LocalDate dateMaj;

    public static Stock nouveau(Long medicamentId, Long pharmacieId) {
        Stock s = new Stock();
        s.medicamentId = medicamentId;
        s.pharmacieId = pharmacieId;
        s.quantiteDisponible = 0;
        s.prixUnitaire = 0.0;
        s.seuilAlerte = 0;
        s.dateMaj = LocalDate.now();
        return s;
    }

    public int quantite() {
        return quantiteDisponible == null ? 0 : quantiteDisponible;
    }

    public boolean estDisponible() {
        return quantite() > 0;
    }

    /** null = inchangé. Les valeurs doivent être positives. */
    public void mettreAJour(Integer quantite, Double prix, Integer seuil) {
        verifierPositifs(quantite, prix, seuil);
        if (quantite != null) quantiteDisponible = quantite;
        if (prix != null) prixUnitaire = prix;
        if (seuil != null) seuilAlerte = seuil;
        dateMaj = LocalDate.now();
    }

    public static void verifierPositifs(Integer quantite, Double prix, Integer seuil) {
        if ((quantite != null && quantite < 0) || (prix != null && prix < 0) || (seuil != null && seuil < 0)) {
            throw new IllegalArgumentException("La quantité, le prix et le seuil doivent être positifs");
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getMedicamentId() {
        return medicamentId;
    }

    public void setMedicamentId(Long medicamentId) {
        this.medicamentId = medicamentId;
    }

    public Long getPharmacieId() {
        return pharmacieId;
    }

    public void setPharmacieId(Long pharmacieId) {
        this.pharmacieId = pharmacieId;
    }

    public Integer getQuantiteDisponible() {
        return quantiteDisponible;
    }

    public void setQuantiteDisponible(Integer quantiteDisponible) {
        this.quantiteDisponible = quantiteDisponible;
    }

    public Integer getSeuilAlerte() {
        return seuilAlerte;
    }

    public void setSeuilAlerte(Integer seuilAlerte) {
        this.seuilAlerte = seuilAlerte;
    }

    public Double getPrixUnitaire() {
        return prixUnitaire;
    }

    public void setPrixUnitaire(Double prixUnitaire) {
        this.prixUnitaire = prixUnitaire;
    }

    public LocalDate getDateMaj() {
        return dateMaj;
    }

    public void setDateMaj(LocalDate dateMaj) {
        this.dateMaj = dateMaj;
    }
}
