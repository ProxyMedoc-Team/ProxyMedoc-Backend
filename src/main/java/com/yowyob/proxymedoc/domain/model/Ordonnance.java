package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * Ordonnance envoyée par un patient à une pharmacie. Cycle de vie :
 * <pre>
 *   EN_ATTENTE ──(pharmacie)──► VALIDEE ──(pharmacie)──► PRETE
 *       │  └────(pharmacie)──► REFUSEE (commentaire requis)
 *       └─(patient, aussi depuis VALIDEE)──► ANNULEE
 * </pre>
 * Donnée médicale : visible uniquement par le patient et la pharmacie destinataire (pas l'admin).
 */
public class Ordonnance {

    private Long id;
    private Long patientId;
    private Long pharmacieId;
    /** Référence du fichier stocké (jamais servi publiquement). */
    private String fichierUrl;
    private String commentairePharmacie;
    private LocalDateTime dateEnvoi;
    private StatutOrdonnance statut;

    private static final Set<StatutOrdonnance> ANNULABLES = Set.of(StatutOrdonnance.EN_ATTENTE, StatutOrdonnance.VALIDEE);

    public static Ordonnance envoyer(Long patientId, Long pharmacieId, String fichierUrl) {
        Ordonnance o = new Ordonnance();
        o.patientId = patientId;
        o.pharmacieId = pharmacieId;
        o.fichierUrl = fichierUrl;
        o.dateEnvoi = LocalDateTime.now();
        o.statut = StatutOrdonnance.EN_ATTENTE;
        return o;
    }

    public boolean estDuPatient(Utilisateur user) {
        return user != null && user.estPatient() && Objects.equals(patientId, user.getId());
    }

    public boolean estDeLaPharmacieDe(Utilisateur user) {
        return user != null && user.gere(pharmacieId);
    }

    public boolean estVisiblePar(Utilisateur user) {
        return estDuPatient(user) || estDeLaPharmacieDe(user);
    }

    public boolean fichierDisponible() {
        return fichierUrl != null && !fichierUrl.isBlank();
    }

    /** Pharmacie : accepter, refuser (motif requis), marquer prête. Patient : annuler. */
    public void changerStatut(Utilisateur acteur, StatutOrdonnance nouveau, String commentaire) {
        switch (nouveau) {
            case ANNULEE -> {
                if (!estDuPatient(acteur)) {
                    throw new AccesRefuseException("Seul le patient peut annuler son ordonnance");
                }
                if (!ANNULABLES.contains(statut)) {
                    throw new TransitionInterditeException("Une ordonnance " + statut + " ne peut plus être annulée");
                }
            }
            case VALIDEE, REFUSEE, PRETE -> {
                if (!estDeLaPharmacieDe(acteur)) {
                    throw new AccesRefuseException("Seule la pharmacie destinataire peut traiter l'ordonnance");
                }
                boolean permise = (statut == StatutOrdonnance.EN_ATTENTE
                        && (nouveau == StatutOrdonnance.VALIDEE || nouveau == StatutOrdonnance.REFUSEE))
                        || (statut == StatutOrdonnance.VALIDEE && nouveau == StatutOrdonnance.PRETE);
                if (!permise) {
                    throw new TransitionInterditeException("Transition " + statut + " → " + nouveau + " non autorisée");
                }
                if (nouveau == StatutOrdonnance.REFUSEE && (commentaire == null || commentaire.isBlank())) {
                    throw new IllegalArgumentException("Le motif du refus est requis");
                }
            }
            default -> throw new TransitionInterditeException("Statut " + nouveau + " non modifiable manuellement");
        }
        statut = nouveau;
        if (commentaire != null && !commentaire.isBlank() && nouveau != StatutOrdonnance.ANNULEE) {
            commentairePharmacie = commentaire.trim();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getPatientId() {
        return patientId;
    }

    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    public Long getPharmacieId() {
        return pharmacieId;
    }

    public void setPharmacieId(Long pharmacieId) {
        this.pharmacieId = pharmacieId;
    }

    public String getFichierUrl() {
        return fichierUrl;
    }

    public void setFichierUrl(String fichierUrl) {
        this.fichierUrl = fichierUrl;
    }

    public String getCommentairePharmacie() {
        return commentairePharmacie;
    }

    public void setCommentairePharmacie(String commentairePharmacie) {
        this.commentairePharmacie = commentairePharmacie;
    }

    public LocalDateTime getDateEnvoi() {
        return dateEnvoi;
    }

    public void setDateEnvoi(LocalDateTime dateEnvoi) {
        this.dateEnvoi = dateEnvoi;
    }

    public StatutOrdonnance getStatut() {
        return statut;
    }

    public void setStatut(StatutOrdonnance statut) {
        this.statut = statut;
    }
}
