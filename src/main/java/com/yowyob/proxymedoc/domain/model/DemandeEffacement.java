package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * CNF-02 : demande d'effacement d'un patient. L'administrateur la décide, toujours avec un motif.
 * Acceptée, elle anonymise le compte ; ce que la loi impose de garder (ordonnances, réservations,
 * reçus) est conservé, rattaché au compte anonymisé.
 */
public class DemandeEffacement {

    public static final int MOTIF_MAX = 1000;

    public enum Statut { EN_ATTENTE, ACCEPTEE, REFUSEE }

    private Long id;
    private Long patientId;
    private Statut statut;
    /** Raison donnée par le patient, facultative. */
    private String motifDemande;
    private LocalDateTime creeLe;
    private Long decidePar;
    private LocalDateTime decideLe;
    private String motifDecision;

    public static DemandeEffacement demander(Utilisateur patient, String motif, LocalDateTime maintenant) {
        DemandeEffacement d = new DemandeEffacement();
        d.patientId = patient.getId();
        d.statut = Statut.EN_ATTENTE;
        d.motifDemande = facultatif(motif);
        d.creeLe = maintenant;
        return d;
    }

    /** 409 si la demande est déjà décidée ; le motif est obligatoire (décision motivée). */
    public void decider(Utilisateur admin, boolean accepter, String motif, LocalDateTime maintenant) {
        if (statut != Statut.EN_ATTENTE) {
            throw new TransitionInterditeException("Cette demande d'effacement est déjà décidée");
        }
        String m = motif == null ? "" : motif.strip();
        if (m.isEmpty()) {
            throw new IllegalArgumentException("Le motif de la décision est obligatoire");
        }
        if (m.length() > MOTIF_MAX) {
            throw new IllegalArgumentException("Le motif dépasse " + MOTIF_MAX + " caractères");
        }
        this.statut = accepter ? Statut.ACCEPTEE : Statut.REFUSEE;
        this.decidePar = admin.getId();
        this.decideLe = maintenant;
        this.motifDecision = m;
    }

    public boolean estEnAttente() {
        return statut == Statut.EN_ATTENTE;
    }

    private static String facultatif(String motif) {
        if (motif == null || motif.isBlank()) {
            return null;
        }
        String m = motif.strip();
        if (m.length() > MOTIF_MAX) {
            throw new IllegalArgumentException("Le motif dépasse " + MOTIF_MAX + " caractères");
        }
        return m;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public Statut getStatut() { return statut; }
    public void setStatut(Statut statut) { this.statut = statut; }
    public String getMotifDemande() { return motifDemande; }
    public void setMotifDemande(String motifDemande) { this.motifDemande = motifDemande; }
    public LocalDateTime getCreeLe() { return creeLe; }
    public void setCreeLe(LocalDateTime creeLe) { this.creeLe = creeLe; }
    public Long getDecidePar() { return decidePar; }
    public void setDecidePar(Long decidePar) { this.decidePar = decidePar; }
    public LocalDateTime getDecideLe() { return decideLe; }
    public void setDecideLe(LocalDateTime decideLe) { this.decideLe = decideLe; }
    public String getMotifDecision() { return motifDecision; }
    public void setMotifDecision(String motifDecision) { this.motifDecision = motifDecision; }
}
