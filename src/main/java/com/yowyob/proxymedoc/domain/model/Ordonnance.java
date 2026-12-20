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
    /** SHA-256 du fichier tel qu'envoyé : repère une même image déjà utilisée (PAP-01). */
    private String empreinte;
    /** Le même fichier a déjà été déposé auparavant. */
    private Boolean doublonSuspect;
    private ResultatVerification resultatVerification;
    private String motifVerification;
    private Long verificateurId;
    private LocalDateTime dateVerification;

    private static final Set<StatutOrdonnance> ANNULABLES = Set.of(StatutOrdonnance.EN_ATTENTE, StatutOrdonnance.VALIDEE);

    public static Ordonnance envoyer(Long patientId, Long pharmacieId, String fichierUrl) {
        return envoyer(patientId, pharmacieId, fichierUrl, null, false);
    }

    public static Ordonnance envoyer(Long patientId, Long pharmacieId, String fichierUrl, String empreinte,
                                     boolean doublonSuspect) {
        Ordonnance o = new Ordonnance();
        o.empreinte = empreinte;
        o.doublonSuspect = doublonSuspect;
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

    /** Pharmacie destinataire, côté titulaire : le préparateur n'a pas accès aux ordonnances (IDN-06). */
    public boolean estDeLaPharmacieDe(Utilisateur user) {
        return user != null && user.gere(pharmacieId) && user.estTitulaire();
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

    /**
     * PAP-02 : le pharmacien de l'officine destinataire indique si l'ordonnance papier est conforme.
     * Un résultat « non conforme » exige un motif. Une ordonnance annulée n'est plus vérifiable.
     */
    public void verifier(Utilisateur acteur, ResultatVerification resultat, String motif, LocalDateTime maintenant) {
        if (!estDeLaPharmacieDe(acteur)) {
            throw new AccesRefuseException("Seule la pharmacie destinataire peut vérifier l'ordonnance");
        }
        if (statut == StatutOrdonnance.ANNULEE) {
            throw new TransitionInterditeException("Une ordonnance annulée ne peut plus être vérifiée");
        }
        if (resultat == null) {
            throw new IllegalArgumentException("Le résultat de la vérification est requis");
        }
        if (resultat == ResultatVerification.NON_CONFORME && (motif == null || motif.isBlank())) {
            throw new IllegalArgumentException("Le motif est requis pour une ordonnance non conforme");
        }
        resultatVerification = resultat;
        motifVerification = motif == null || motif.isBlank() ? null : motif.trim();
        verificateurId = acteur.getId();
        dateVerification = maintenant;
    }

    public boolean estDoublonSuspect() {
        return Boolean.TRUE.equals(doublonSuspect);
    }

    public String getEmpreinte() {
        return empreinte;
    }

    public void setEmpreinte(String empreinte) {
        this.empreinte = empreinte;
    }

    public Boolean getDoublonSuspect() {
        return doublonSuspect;
    }

    public void setDoublonSuspect(Boolean doublonSuspect) {
        this.doublonSuspect = doublonSuspect;
    }

    public ResultatVerification getResultatVerification() {
        return resultatVerification;
    }

    public void setResultatVerification(ResultatVerification resultatVerification) {
        this.resultatVerification = resultatVerification;
    }

    public String getMotifVerification() {
        return motifVerification;
    }

    public void setMotifVerification(String motifVerification) {
        this.motifVerification = motifVerification;
    }

    public Long getVerificateurId() {
        return verificateurId;
    }

    public void setVerificateurId(Long verificateurId) {
        this.verificateurId = verificateurId;
    }

    public LocalDateTime getDateVerification() {
        return dateVerification;
    }

    public void setDateVerification(LocalDateTime dateVerification) {
        this.dateVerification = dateVerification;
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
