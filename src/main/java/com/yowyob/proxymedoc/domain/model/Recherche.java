package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/**
 * Trace d'une recherche de médicament par un patient (statistiques admin).
 */
public class Recherche {

    private Long id;
    private String terme;
    private LocalDateTime dateRecherche;
    /** Utilisateur connecté au moment de la recherche (null si anonyme). */
    private Long utilisateurId;
    private Integer nombreResultats;

    public static Recherche de(String terme, Long utilisateurId, int nombreResultats) {
        Recherche r = new Recherche();
        String t = terme.trim();
        r.terme = t.length() > 255 ? t.substring(0, 255) : t;
        r.utilisateurId = utilisateurId;
        r.nombreResultats = nombreResultats;
        r.dateRecherche = LocalDateTime.now();
        return r;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTerme() {
        return terme;
    }

    public void setTerme(String terme) {
        this.terme = terme;
    }

    public LocalDateTime getDateRecherche() {
        return dateRecherche;
    }

    public void setDateRecherche(LocalDateTime dateRecherche) {
        this.dateRecherche = dateRecherche;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    public void setUtilisateurId(Long utilisateurId) {
        this.utilisateurId = utilisateurId;
    }

    public Integer getNombreResultats() {
        return nombreResultats;
    }

    public void setNombreResultats(Integer nombreResultats) {
        this.nombreResultats = nombreResultats;
    }
}
