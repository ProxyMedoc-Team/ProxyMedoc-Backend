package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.service.Geo;

/**
 * NOT-04 : un patient demande à être prévenu quand un produit précis redevient disponible dans une
 * zone. L'alerte vaut {@value #DUREE_JOURS} jours, ne réserve rien et ne se déclenche qu'une fois.
 * Le produit est désigné par sa clé normalisée ({@link CleProduit}), faute de référentiel commun.
 */
public class AlerteDisponibilite {

    public static final int DUREE_JOURS = 30;
    public static final double RAYON_MAX_KM = 20;
    public static final double RAYON_PAR_DEFAUT_KM = 5;
    public static final int MAX_ACTIVES = 20;

    private Long id;
    private Long patientId;
    private String denomination;
    private String dosage;
    private String forme;
    /** Libellé saisi par le patient, pour son affichage (jamais envoyé en notification). */
    private String libelle;
    private Double latitude;
    private Double longitude;
    private Double rayonKm;
    private LocalDateTime creeLe;
    private LocalDateTime expireLe;
    private LocalDateTime declencheeLe;
    private Long pharmacieId;
    private LocalDateTime supprimeeLe;

    public static AlerteDisponibilite creer(Long patientId, String denomination, String dosage, String forme,
                                            Double latitude, Double longitude, Double rayonKm, LocalDateTime maintenant) {
        if (denomination == null || denomination.isBlank()) {
            throw new IllegalArgumentException("Le nom du produit est requis");
        }
        if (latitude == null || longitude == null) {
            throw new IllegalArgumentException("La position (lat, lon) est requise");
        }
        Geo.exigerCameroun(latitude, longitude, "La zone de l'alerte");
        double rayon = rayonKm == null ? RAYON_PAR_DEFAUT_KM : rayonKm;
        if (rayon <= 0 || rayon > RAYON_MAX_KM) {
            throw new IllegalArgumentException("Le rayon doit être compris entre 0 et " + (int) RAYON_MAX_KM + " km");
        }
        CleProduit cle = CleProduit.de(denomination, dosage, forme);
        AlerteDisponibilite a = new AlerteDisponibilite();
        a.patientId = patientId;
        a.denomination = cle.denomination();
        a.dosage = cle.dosage();
        a.forme = cle.forme();
        a.libelle = libelle(denomination, dosage, forme);
        a.latitude = latitude;
        a.longitude = longitude;
        a.rayonKm = rayon;
        a.creeLe = maintenant;
        a.expireLe = maintenant.plusDays(DUREE_JOURS);
        return a;
    }

    public CleProduit cle() {
        return new CleProduit(denomination, dosage, forme);
    }

    /** En attente : ni déclenchée, ni supprimée, ni expirée. */
    public boolean estActive(LocalDateTime maintenant) {
        return declencheeLe == null && supprimeeLe == null && expireLe != null && expireLe.isAfter(maintenant);
    }

    /** Statut affiché : ACTIVE, DECLENCHEE, EXPIREE. */
    public String statut(LocalDateTime maintenant) {
        if (declencheeLe != null) {
            return "DECLENCHEE";
        }
        return estActive(maintenant) ? "ACTIVE" : "EXPIREE";
    }

    /** Le point (une officine) est-il dans la zone de l'alerte ? */
    public boolean couvre(Double lat, Double lon) {
        return lat != null && lon != null && Geo.distanceKm(latitude, longitude, lat, lon) <= rayonKm;
    }

    private static String libelle(String denomination, String dosage, String forme) {
        StringBuilder sb = new StringBuilder(denomination.trim());
        if (dosage != null && !dosage.isBlank()) sb.append(' ').append(dosage.trim());
        if (forme != null && !forme.isBlank()) sb.append(" (").append(forme.trim()).append(')');
        return sb.length() > 255 ? sb.substring(0, 255) : sb.toString();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public String getDenomination() { return denomination; }
    public void setDenomination(String denomination) { this.denomination = denomination; }
    public String getDosage() { return dosage; }
    public void setDosage(String dosage) { this.dosage = dosage; }
    public String getForme() { return forme; }
    public void setForme(String forme) { this.forme = forme; }
    public String getLibelle() { return libelle; }
    public void setLibelle(String libelle) { this.libelle = libelle; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public Double getRayonKm() { return rayonKm; }
    public void setRayonKm(Double rayonKm) { this.rayonKm = rayonKm; }
    public LocalDateTime getCreeLe() { return creeLe; }
    public void setCreeLe(LocalDateTime creeLe) { this.creeLe = creeLe; }
    public LocalDateTime getExpireLe() { return expireLe; }
    public void setExpireLe(LocalDateTime expireLe) { this.expireLe = expireLe; }
    public LocalDateTime getDeclencheeLe() { return declencheeLe; }
    public void setDeclencheeLe(LocalDateTime declencheeLe) { this.declencheeLe = declencheeLe; }
    public Long getPharmacieId() { return pharmacieId; }
    public void setPharmacieId(Long pharmacieId) { this.pharmacieId = pharmacieId; }
    public LocalDateTime getSupprimeeLe() { return supprimeeLe; }
    public void setSupprimeeLe(LocalDateTime supprimeeLe) { this.supprimeeLe = supprimeeLe; }
}
