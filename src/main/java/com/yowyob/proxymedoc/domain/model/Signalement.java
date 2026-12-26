package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * SIG-01 : un patient signale un prix, un stock ou des horaires faux. L'officine le traite par une
 * réponse, sans jamais connaître l'identité du patient (le {@code patientId} ne sort pas du back).
 */
public class Signalement {

    public static final int TEXTE_MAX = 1000;

    public enum Type { PRIX, STOCK, HORAIRES }

    public enum Statut { OUVERT, TRAITE }

    private Long id;
    private Long patientId;
    private Long pharmacieId;
    private Type type;
    /** Offre concernée : id public de l'offre (médicament du catalogue de l'officine), facultatif. */
    private Long offreId;
    private String message;
    private Statut statut;
    private LocalDateTime creeLe;
    private String reponse;
    private Long traitePar;
    private LocalDateTime traiteLe;

    public static Signalement signaler(Utilisateur patient, Long pharmacieId, Type type, Long offreId, String message,
                                       LocalDateTime maintenant) {
        if (pharmacieId == null) {
            throw new IllegalArgumentException("L'officine est obligatoire");
        }
        if (type == null) {
            throw new IllegalArgumentException("Le type est obligatoire (PRIX, STOCK ou HORAIRES)");
        }
        Signalement s = new Signalement();
        s.patientId = patient.getId();
        s.pharmacieId = pharmacieId;
        s.type = type;
        s.offreId = offreId;
        s.message = texte(message, "Le message");
        s.statut = Statut.OUVERT;
        s.creeLe = maintenant;
        return s;
    }

    /** 409 si déjà traité. */
    public void traiter(Utilisateur membre, String reponse, LocalDateTime maintenant) {
        if (statut != Statut.OUVERT) {
            throw new TransitionInterditeException("Ce signalement est déjà traité");
        }
        this.reponse = texte(reponse, "La réponse");
        this.statut = Statut.TRAITE;
        this.traitePar = membre.getId();
        this.traiteLe = maintenant;
    }

    public static Type type(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return Type.valueOf(valeur.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Type de signalement inconnu : " + valeur + " (PRIX, STOCK ou HORAIRES)");
        }
    }

    private static String texte(String valeur, String libelle) {
        String t = valeur == null ? "" : valeur.strip();
        if (t.isEmpty()) {
            throw new IllegalArgumentException(libelle + " est vide");
        }
        if (t.length() > TEXTE_MAX) {
            throw new IllegalArgumentException(libelle + " dépasse " + TEXTE_MAX + " caractères");
        }
        return t;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPatientId() { return patientId; }
    public void setPatientId(Long patientId) { this.patientId = patientId; }
    public Long getPharmacieId() { return pharmacieId; }
    public void setPharmacieId(Long pharmacieId) { this.pharmacieId = pharmacieId; }
    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }
    public Long getOffreId() { return offreId; }
    public void setOffreId(Long offreId) { this.offreId = offreId; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public Statut getStatut() { return statut; }
    public void setStatut(Statut statut) { this.statut = statut; }
    public LocalDateTime getCreeLe() { return creeLe; }
    public void setCreeLe(LocalDateTime creeLe) { this.creeLe = creeLe; }
    public String getReponse() { return reponse; }
    public void setReponse(String reponse) { this.reponse = reponse; }
    public Long getTraitePar() { return traitePar; }
    public void setTraitePar(Long traitePar) { this.traitePar = traitePar; }
    public LocalDateTime getTraiteLe() { return traiteLe; }
    public void setTraiteLe(LocalDateTime traiteLe) { this.traiteLe = traiteLe; }
}
