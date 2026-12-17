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
    /** Unités déjà promises à des réservations actives (EN_ATTENTE ou VALIDE). */
    private Integer quantiteBloquee;
    /** En dessous de cette quantité, la pharmacie est prévenue (« stock bas »). */
    private Integer seuilAlerte;
    /** Prix en francs CFA (XAF), nombre entier. */
    private Integer prixUnitaire;
    private LocalDate dateMaj;

    public static Stock nouveau(Long medicamentId, Long pharmacieId) {
        Stock s = new Stock();
        s.medicamentId = medicamentId;
        s.pharmacieId = pharmacieId;
        s.quantiteDisponible = 0;
        s.quantiteBloquee = 0;
        s.prixUnitaire = 0;
        s.seuilAlerte = 0;
        s.dateMaj = LocalDate.now();
        return s;
    }

    public int quantite() {
        return quantiteDisponible == null ? 0 : quantiteDisponible;
    }

    public int quantiteBloquee() {
        return quantiteBloquee == null ? 0 : quantiteBloquee;
    }

    /** Ce qui reste réellement réservable : stock physique moins les réservations actives. */
    public int disponible() {
        return Math.max(0, quantite() - quantiteBloquee());
    }

    public boolean estDisponible() {
        return disponible() > 0;
    }

    /** Indicateur public : rupture, stock faible (disponible ≤ seuil d'alerte) ou disponible. */
    public IndicateurStock indicateur() {
        int disponible = disponible();
        if (disponible == 0) {
            return IndicateurStock.RUPTURE;
        }
        int seuil = seuilAlerte == null ? 0 : seuilAlerte;
        return disponible <= seuil ? IndicateurStock.STOCK_FAIBLE : IndicateurStock.DISPONIBLE;
    }

    public boolean estBloque() {
        return quantiteBloquee() > 0;
    }

    /** null = inchangé. Les valeurs doivent être positives et ne pas passer sous le stock bloqué. */
    public void mettreAJour(Integer quantite, Integer prix, Integer seuil) {
        verifierPositifs(quantite, prix, seuil);
        if (quantite != null && quantite < quantiteBloquee()) {
            throw new IllegalArgumentException("La quantité disponible ne peut pas être inférieure aux "
                    + quantiteBloquee() + " unité(s) déjà réservée(s)");
        }
        if (quantite != null) quantiteDisponible = quantite;
        if (prix != null) prixUnitaire = prix;
        if (seuil != null) seuilAlerte = seuil;
        dateMaj = LocalDate.now();
    }

    public static void verifierPositifs(Integer quantite, Integer prix, Integer seuil) {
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

    public Integer getQuantiteBloquee() {
        return quantiteBloquee;
    }

    public void setQuantiteBloquee(Integer quantiteBloquee) {
        this.quantiteBloquee = quantiteBloquee;
    }

    public Integer getSeuilAlerte() {
        return seuilAlerte;
    }

    public void setSeuilAlerte(Integer seuilAlerte) {
        this.seuilAlerte = seuilAlerte;
    }

    public Integer getPrixUnitaire() {
        return prixUnitaire;
    }

    public void setPrixUnitaire(Integer prixUnitaire) {
        this.prixUnitaire = prixUnitaire;
    }

    public LocalDate getDateMaj() {
        return dateMaj;
    }

    public void setDateMaj(LocalDate dateMaj) {
        this.dateMaj = dateMaj;
    }
}
