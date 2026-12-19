package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Offre d'un médicament dans UNE officine (bloc 2) : prix, visibilité et stock. Le catalogue est
 * propre à chaque officine : un médicament n'a qu'une offre, celle de son officine.
 *
 * <p>Trois quantités à ne pas confondre :</p>
 * <ul>
 *   <li><b>physique</b> ({@code quantiteDisponible}, nom historique de la colonne) : en rayon ;</li>
 *   <li><b>bloqué</b> ({@code quantiteBloquee}) : réservé, géré par le bloc 4 ;</li>
 *   <li><b>disponible</b> = physique − bloqué : ce qu'un patient peut encore réserver.</li>
 * </ul>
 * Le physique n'est jamais écrit directement : il ne change que par un {@link MouvementStock}
 * (STK-02), appliqué en base par une écriture conditionnelle qui garantit 0 ≤ bloqué ≤ physique.
 */
public class Stock {

    /** Sans seuil d'alerte, « stock faible » à partir de ce disponible (affichage public). */
    public static final int FAIBLE_PAR_DEFAUT = 2;

    private Long id;
    private Long medicamentId;
    private Long pharmacieId;
    /** Stock PHYSIQUE (nom historique de la colonne). Écrit uniquement par les mouvements. */
    private Integer quantiteDisponible;
    /** Stock réservé (bloc 4). Jamais écrit par le bloc 2. */
    private Integer quantiteBloquee;
    /** STK-03 : quand le disponible atteint ce seuil (ou passe dessous), l'officine est prévenue (0 = pas d'alerte). */
    private Integer seuilAlerte;
    /** Prix en francs CFA (XAF), nombre entier. */
    private Integer prixUnitaire;
    private LocalDateTime prixMaj;
    /** Visible du public (recherche, fiche de l'officine). */
    private Boolean publiee;
    /** Peut être délivrée ; sinon jamais présentée comme disponible. */
    private Boolean delivrable;
    /** STK-05 : une offre retirée est désactivée, jamais supprimée (réservations et reçus restent). */
    private Boolean active;
    private LocalDate dateMaj;
    /** Dernière mise à jour (prix, visibilité ou stock), montrée au public. */
    private LocalDateTime majLe;

    public static Stock nouveau(Long medicamentId, Long pharmacieId) {
        Stock s = new Stock();
        s.medicamentId = medicamentId;
        s.pharmacieId = pharmacieId;
        s.quantiteDisponible = 0;
        s.quantiteBloquee = 0;
        s.prixUnitaire = 0;
        s.seuilAlerte = 0;
        s.publiee = true;
        s.delivrable = true;
        s.active = true;
        s.prixMaj = LocalDateTime.now();
        s.toucher();
        return s;
    }

    // ------------------------------------------------------------------ quantités

    public int physique() {
        return quantiteDisponible == null ? 0 : quantiteDisponible;
    }

    /** Nom historique : le stock physique. */
    public int quantite() {
        return physique();
    }

    public int bloque() {
        return quantiteBloquee == null ? 0 : quantiteBloquee;
    }

    /** Unités déjà promises à des réservations actives (nom utilisé par le bloc 4). */
    public int quantiteBloquee() {
        return bloque();
    }

    public boolean estBloque() {
        return bloque() > 0;
    }

    /** Ce qu'un patient peut encore réserver. */
    public int disponible() {
        return Math.max(0, physique() - bloque());
    }

    public int seuil() {
        return seuilAlerte == null ? 0 : seuilAlerte;
    }

    public boolean estActive() {
        return !Boolean.FALSE.equals(active);
    }

    public boolean estPubliee() {
        return !Boolean.FALSE.equals(publiee);
    }

    public boolean estDelivrable() {
        return !Boolean.FALSE.equals(delivrable);
    }

    /** Montrée au public : active et publiée. */
    public boolean estVisibleDuPublic() {
        return estActive() && estPubliee();
    }

    /** Réservable maintenant : visible, délivrable et au moins une boîte disponible. */
    public boolean estDisponible() {
        return estVisibleDuPublic() && estDelivrable() && disponible() > 0;
    }

    /** Disponible au seuil ou en dessous : à réapprovisionner (STK-03). */
    public boolean estSousSeuil() {
        return seuil() > 0 && disponible() <= seuil();
    }

    /** STK-04 : ce que voit le public, jamais la quantité exacte. */
    public IndicateurStock indicateur() {
        if (!estDelivrable()) {
            return IndicateurStock.NON_DELIVRABLE;
        }
        int d = disponible();
        if (d <= 0) {
            return IndicateurStock.RUPTURE;
        }
        return d <= (seuil() > 0 ? seuil() : FAIBLE_PAR_DEFAUT) ? IndicateurStock.STOCK_FAIBLE : IndicateurStock.DISPONIBLE;
    }

    /**
     * STK-03 : vrai si le disponible vient d'atteindre le seuil ou de passer dessous (et non s'il y était déjà), pour
     * ne prévenir qu'une fois. Utilisable aussi par le bloc 4 quand il bloque du stock.
     */
    public static boolean seuilFranchi(int disponibleAvant, int disponibleApres, int seuil) {
        return seuil > 0 && disponibleAvant > seuil && disponibleApres <= seuil;
    }

    // ------------------------------------------------------------------ offre (STK-01, STK-05)

    /** null = inchangé. Le prix est en XAF entiers ; le stock ne se modifie pas ici (mouvements). */
    public void modifierOffre(Long prix, Boolean publiee, Boolean delivrable, Integer seuil) {
        verifierPrix(prix);
        if (seuil != null && (seuil < 0 || seuil > 100_000)) {
            throw new IllegalArgumentException("Le seuil d'alerte doit être compris entre 0 et 100000");
        }
        if (prix != null && (prixUnitaire == null || prixUnitaire.longValue() != prix)) {
            prixUnitaire = prix.intValue();
            prixMaj = LocalDateTime.now();
        }
        if (publiee != null) {
            this.publiee = publiee;
        }
        if (delivrable != null) {
            this.delivrable = delivrable;
        }
        if (seuil != null) {
            seuilAlerte = seuil;
        }
        toucher();
    }

    public void desactiver() {
        active = false;
        toucher();
    }

    public void reactiver() {
        active = true;
        toucher();
    }

    public static void verifierPrix(Long prix) {
        if (prix != null && (prix < 0 || prix > 10_000_000)) {
            throw new IllegalArgumentException("Le prix doit être un montant en FCFA compris entre 0 et 10 000 000");
        }
    }

    /** Anciennes routes : prix éventuellement décimal, arrondi au franc. */
    public static Long arrondirPrix(Double prix) {
        if (prix == null) {
            return null;
        }
        if (prix.isNaN() || prix.isInfinite()) {
            throw new IllegalArgumentException("Prix invalide");
        }
        return Math.round(prix);
    }

    private void toucher() {
        majLe = LocalDateTime.now();
        dateMaj = majLe.toLocalDate();
    }

    // ------------------------------------------------------------------ accesseurs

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

    public LocalDateTime getPrixMaj() {
        return prixMaj;
    }

    public void setPrixMaj(LocalDateTime prixMaj) {
        this.prixMaj = prixMaj;
    }

    public Boolean getPubliee() {
        return publiee;
    }

    public void setPubliee(Boolean publiee) {
        this.publiee = publiee;
    }

    public Boolean getDelivrable() {
        return delivrable;
    }

    public void setDelivrable(Boolean delivrable) {
        this.delivrable = delivrable;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public LocalDate getDateMaj() {
        return dateMaj;
    }

    public void setDateMaj(LocalDate dateMaj) {
        this.dateMaj = dateMaj;
    }

    public LocalDateTime getMajLe() {
        return majLe;
    }

    public void setMajLe(LocalDateTime majLe) {
        this.majLe = majLe;
    }
}
