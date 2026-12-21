package com.yowyob.proxymedoc.domain.model;

import java.time.Duration;
import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * PHA-03 : période de garde déclarée par une officine. Elle ne compte (état DE_GARDE, liste des
 * gardes) qu'une fois validée par un administrateur. Heures locales du Cameroun.
 */
public class Garde {

    public static final Duration DUREE_MAX = Duration.ofDays(7);
    public static final int MOTIF_MAX = 255;

    private Long id;
    private Long pharmacieId;
    private LocalDateTime debut;
    private LocalDateTime fin;
    private StatutGarde statut;
    private String motifRejet;
    private Long demandePar;
    private Long decidePar;
    private LocalDateTime dateDemande;
    private LocalDateTime dateDecision;

    public static Garde demander(Long pharmacieId, LocalDateTime debut, LocalDateTime fin, Long auteurId,
                                 LocalDateTime maintenant) {
        if (debut == null || fin == null) {
            throw new IllegalArgumentException("Le début et la fin de la garde sont requis (AAAA-MM-JJTHH:mm)");
        }
        if (!fin.isAfter(debut)) {
            throw new IllegalArgumentException("La fin de la garde doit suivre son début");
        }
        if (Duration.between(debut, fin).compareTo(DUREE_MAX) > 0) {
            throw new IllegalArgumentException("Une garde dure au plus 7 jours");
        }
        if (!fin.isAfter(maintenant)) {
            throw new IllegalArgumentException("Cette période de garde est déjà passée");
        }
        Garde g = new Garde();
        g.pharmacieId = pharmacieId;
        g.debut = debut;
        g.fin = fin;
        g.statut = StatutGarde.EN_ATTENTE;
        g.demandePar = auteurId;
        g.dateDemande = maintenant;
        return g;
    }

    public boolean couvre(LocalDateTime instant) {
        return statut == StatutGarde.VALIDEE && !instant.isBefore(debut) && instant.isBefore(fin);
    }

    public boolean chevauche(LocalDateTime autreDebut, LocalDateTime autreFin) {
        return debut.isBefore(autreFin) && autreDebut.isBefore(fin);
    }

    public void verifierEnAttente() {
        if (statut != StatutGarde.EN_ATTENTE) {
            throw new TransitionInterditeException("Cette garde a déjà été traitée (" + statut + ")");
        }
    }

    /** L'officine peut retirer une demande, ou une garde validée pas encore terminée. */
    public void verifierAnnulable(LocalDateTime maintenant) {
        if (statut == StatutGarde.EN_ATTENTE) {
            return;
        }
        if (statut == StatutGarde.VALIDEE && fin.isAfter(maintenant)) {
            return;
        }
        throw new TransitionInterditeException("Cette garde ne peut plus être annulée (" + statut + ")");
    }

    public static String verifierMotif(String motif) {
        String m = motif == null ? "" : motif.trim();
        if (m.isEmpty()) {
            throw new IllegalArgumentException("Le motif du rejet est requis");
        }
        if (m.length() > MOTIF_MAX) {
            throw new IllegalArgumentException("Le motif ne doit pas dépasser " + MOTIF_MAX + " caractères");
        }
        return m;
    }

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

    public LocalDateTime getDebut() {
        return debut;
    }

    public void setDebut(LocalDateTime debut) {
        this.debut = debut;
    }

    public LocalDateTime getFin() {
        return fin;
    }

    public void setFin(LocalDateTime fin) {
        this.fin = fin;
    }

    public StatutGarde getStatut() {
        return statut;
    }

    public void setStatut(StatutGarde statut) {
        this.statut = statut;
    }

    public String getMotifRejet() {
        return motifRejet;
    }

    public void setMotifRejet(String motifRejet) {
        this.motifRejet = motifRejet;
    }

    public Long getDemandePar() {
        return demandePar;
    }

    public void setDemandePar(Long demandePar) {
        this.demandePar = demandePar;
    }

    public Long getDecidePar() {
        return decidePar;
    }

    public void setDecidePar(Long decidePar) {
        this.decidePar = decidePar;
    }

    public LocalDateTime getDateDemande() {
        return dateDemande;
    }

    public void setDateDemande(LocalDateTime dateDemande) {
        this.dateDemande = dateDemande;
    }

    public LocalDateTime getDateDecision() {
        return dateDecision;
    }

    public void setDateDecision(LocalDateTime dateDecision) {
        this.dateDecision = dateDecision;
    }
}
