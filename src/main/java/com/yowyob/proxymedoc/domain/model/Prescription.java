package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.service.Empreinte;

/**
 * Ordonnance numérique rédigée par un médecin habilité pour un patient (bloc 3, ORD-01 à ORD-07).
 * <pre>
 *   BROUILLON ──émettre (médecin habilité)──► EMISE ──(calculé)──► PARTIELLEMENT / TOTALEMENT DÉLIVRÉE
 *       │                                       ├──annuler le reliquat (médecin)──► ANNULEE
 *   supprimer                                   ├──corriger, avant toute délivrance (médecin)──► REMPLACEE
 *                                               └──date dépassée (tâche planifiée)──► EXPIREE
 * </pre>
 * Une prescription d'origine {@link OrigineOrdonnance#NUMERISEE} est la transcription, par
 * l'officine, d'une ordonnance papier vérifiée (PAP-03) : elle naît EMISE, sans médecin ni
 * signature, et ne sert qu'à réserver et à délivrer.
 * Une prescription émise n'est plus jamais modifiée (invariant I8) : son empreinte SHA-256 le
 * permet de le vérifier. L'identifiant est un UUID (non devinable) ; le code {@code ORD-AAAA-NNNNNN}
 * sert seulement à l'affichage et ne donne aucun droit.
 */
public class Prescription {

    public static final int EXPIRATION_PAR_DEFAUT_JOURS = 90;
    public static final int EXPIRATION_MAX_JOURS = 365;
    public static final String MENTION_SIGNATURE = "Signature technique, sans valeur légale";
    public static final String MENTION_NUMERISEE = "Transcription d'une ordonnance papier, non signée";

    private UUID id;
    private String code;
    private Long medecinId;
    private Long patientId;
    private StatutPrescription statut;
    private LocalDateTime dateCreation;
    private LocalDateTime dateEmission;
    private LocalDate dateExpiration;
    private String empreinte;
    private String motifAnnulation;
    private OrigineOrdonnance origine;
    /** ORD-05 : version précédente que celle-ci corrige. */
    private UUID remplaceId;
    /** ORD-05 : version qui corrige celle-ci (statut REMPLACEE). */
    private UUID remplaceeParId;
    /** PAP-03 : ordonnance papier transcrite. */
    private Long ordonnancePapierId;
    /** PAP-03 : utilisateur de l'officine qui a saisi la transcription. */
    private Long transcripteurId;
    private Long version;

    /** ORD-01 : brouillon vide, modifiable par son seul auteur. */
    public static Prescription creer(Utilisateur medecin, Utilisateur patient, LocalDateTime maintenant) {
        if (medecin == null || !medecin.estMedecin()) {
            throw new AccesRefuseException("Seul un médecin peut rédiger une ordonnance");
        }
        if (patient == null || !patient.estPatient()) {
            throw new IllegalArgumentException("Patient introuvable");
        }
        Prescription p = new Prescription();
        p.id = UUID.randomUUID();
        p.medecinId = medecin.getId();
        p.patientId = patient.getId();
        p.statut = StatutPrescription.BROUILLON;
        p.origine = OrigineOrdonnance.ELECTRONIQUE;
        p.dateCreation = maintenant;
        return p;
    }

    /**
     * PAP-03 : transcription d'une ordonnance papier par l'officine destinataire, une fois
     * l'ordonnance vérifiée conforme (PAP-02). Elle est émise d'emblée, sans médecin ni empreinte.
     *
     * @param numero numéro séquentiel unique, fourni par la base (code {@code NUM-AAAA-NNNNNN})
     */
    public static Prescription transcrire(Ordonnance papier, Utilisateur titulaire, long numero,
                                          LocalDateTime maintenant) {
        verifierTranscriptible(papier, titulaire);
        Prescription p = new Prescription();
        p.id = UUID.randomUUID();
        p.origine = OrigineOrdonnance.NUMERISEE;
        p.ordonnancePapierId = papier.getId();
        p.transcripteurId = titulaire.getId();
        p.patientId = papier.getPatientId();
        p.statut = StatutPrescription.EMISE;
        p.dateCreation = maintenant;
        p.dateEmission = maintenant;
        p.dateExpiration = maintenant.toLocalDate().plusDays(EXPIRATION_PAR_DEFAUT_JOURS);
        p.code = String.format("NUM-%d-%06d", maintenant.getYear(), numero);
        return p;
    }

    /** Contrôles de {@link #transcrire}, sans rien créer : permet de refuser avant de consommer un numéro. */
    public static void verifierTranscriptible(Ordonnance papier, Utilisateur titulaire) {
        if (papier == null || !papier.estDeLaPharmacieDe(titulaire)) {
            throw new AccesRefuseException("Seule l'officine destinataire peut transcrire cette ordonnance");
        }
        if (papier.getStatut() == StatutOrdonnance.ANNULEE || papier.getStatut() == StatutOrdonnance.REFUSEE) {
            throw new TransitionInterditeException("Une ordonnance " + papier.getStatut()
                    + " ne peut pas être transcrite");
        }
        if (papier.getResultatVerification() != ResultatVerification.CONFORME) {
            throw new TransitionInterditeException(
                    "L'ordonnance papier doit d'abord être vérifiée conforme avant d'être transcrite");
        }
    }

    public boolean estNumerisee() {
        return origine == OrigineOrdonnance.NUMERISEE;
    }

    public boolean estDuMedecin(Utilisateur user) {
        return user != null && user.estMedecin() && medecinId != null && Objects.equals(medecinId, user.getId());
    }

    public boolean estDuPatient(Utilisateur user) {
        return user != null && user.estPatient() && Objects.equals(patientId, user.getId());
    }

    public boolean estBrouillon() {
        return statut == StatutPrescription.BROUILLON;
    }

    /** Émise, ni annulée ni expirée (le jour d'expiration est encore valable). */
    public boolean estActive(LocalDate aujourdHui) {
        return statut == StatutPrescription.EMISE
                && (dateExpiration == null || !aujourdHui.isAfter(dateExpiration));
    }

    /**
     * ORD-03 : le médecin voit celles qu'il a rédigées ; le patient, les siennes une fois émises ;
     * l'officine, celle qui lui est partagée tant qu'elle est active. L'administrateur, jamais.
     */
    public boolean estVisiblePar(Utilisateur user, boolean partageActifVersSonOfficine, LocalDate aujourdHui) {
        if (estDuMedecin(user)) {
            return true;
        }
        if (estDuPatient(user)) {
            return !estBrouillon();
        }
        // Côté officine, seul le titulaire lit l'ordonnance (IDN-06 : le préparateur n'y a pas accès).
        return user != null && user.getRole() == Role.PHARMACIE && user.estTitulaire() && partageActifVersSonOfficine
                && estActive(aujourdHui);
    }

    /** ORD-01 : seul le brouillon est modifiable, par son auteur. */
    public void verifierModifiable(Utilisateur medecin) {
        if (!estDuMedecin(medecin)) {
            throw new AccesRefuseException("Seul le médecin auteur peut modifier cette ordonnance");
        }
        if (!estBrouillon()) {
            throw new TransitionInterditeException("Une ordonnance émise ne peut plus être modifiée");
        }
    }

    /**
     * ORD-02 : verrouille la prescription, lui attribue son code d'affichage, son expiration et
     * son empreinte.
     *
     * @param habilite  habilitation du médecin, vérifiée au moment de l'émission
     * @param numero    numéro séquentiel unique, fourni par la base
     * @param expiration date choisie par le médecin, ou {@code null} pour la durée par défaut
     */
    public void emettre(Utilisateur medecin, boolean habilite, List<LignePrescription> lignes, long numero,
                        LocalDate expiration, LocalDateTime maintenant) {
        LocalDate fin = verifierEmission(medecin, habilite, lignes, expiration, maintenant.toLocalDate());
        LocalDate aujourdHui = maintenant.toLocalDate();
        dateEmission = maintenant;
        dateExpiration = fin;
        code = String.format("ORD-%d-%06d", aujourdHui.getYear(), numero);
        statut = StatutPrescription.EMISE;
        empreinte = calculerEmpreinte(lignes);
    }

    /**
     * Contrôles préalables à l'émission, sans rien modifier : permet de refuser avant de consommer
     * un numéro de code.
     *
     * @return la date d'expiration retenue
     */
    public LocalDate verifierEmission(Utilisateur medecin, boolean habilite, List<LignePrescription> lignes,
                                      LocalDate expiration, LocalDate aujourdHui) {
        verifierModifiable(medecin);
        if (!habilite) {
            throw new AccesRefuseException("Votre habilitation de prescripteur n'est pas valide : émission impossible");
        }
        if (lignes == null || lignes.isEmpty()) {
            throw new IllegalArgumentException("L'ordonnance doit contenir au moins une ligne");
        }
        LocalDate fin = expiration != null ? expiration : aujourdHui.plusDays(EXPIRATION_PAR_DEFAUT_JOURS);
        if (!fin.isAfter(aujourdHui) || fin.isAfter(aujourdHui.plusDays(EXPIRATION_MAX_JOURS))) {
            throw new IllegalArgumentException("La date d'expiration doit tomber dans les " + EXPIRATION_MAX_JOURS
                    + " prochains jours");
        }
        return fin;
    }

    /** ORD-04 : annule le reliquat. Refusé si tout a déjà été délivré (rien à annuler). */
    public void annuler(Utilisateur medecin, String motif, List<LignePrescription> lignes) {
        if (estNumerisee()) {
            throw new TransitionInterditeException("Une ordonnance numérisée n'a pas de prescripteur : "
                    + "elle ne peut pas être annulée par cette voie");
        }
        if (!estDuMedecin(medecin)) {
            throw new AccesRefuseException("Seul le médecin auteur peut annuler cette ordonnance");
        }
        if (statut != StatutPrescription.EMISE) {
            throw new TransitionInterditeException("Une ordonnance " + statut + " ne peut pas être annulée");
        }
        if (etat(lignes) == EtatPrescription.TOTALEMENT_DELIVREE) {
            throw new TransitionInterditeException("Tout a déjà été délivré : il n'y a plus de reliquat à annuler");
        }
        if (motif == null || motif.isBlank()) {
            throw new IllegalArgumentException("Le motif de l'annulation est requis");
        }
        statut = StatutPrescription.ANNULEE;
        motifAnnulation = motif.trim();
    }

    /**
     * ORD-05 : corrige une ordonnance émise. Elle passe à REMPLACEE et un nouveau brouillon, lié,
     * reprend le même patient ; le médecin y recopie les lignes, les corrige puis l'émet. Refusé dès
     * qu'une quantité a été délivrée, ou tant qu'une réservation en bloque une partie.
     *
     * @return le nouveau brouillon (sans lignes : le service les recopie)
     */
    public Prescription remplacer(Utilisateur medecin, List<LignePrescription> lignes, LocalDateTime maintenant) {
        if (estNumerisee()) {
            throw new TransitionInterditeException("Une ordonnance numérisée ne peut pas être corrigée par un médecin");
        }
        if (!estDuMedecin(medecin)) {
            throw new AccesRefuseException("Seul le médecin auteur peut corriger cette ordonnance");
        }
        if (statut != StatutPrescription.EMISE) {
            throw new TransitionInterditeException("Une ordonnance " + statut + " ne peut pas être corrigée");
        }
        if (!estActive(maintenant.toLocalDate())) {
            throw new TransitionInterditeException("Une ordonnance expirée ne peut pas être corrigée");
        }
        if (lignes != null && lignes.stream().anyMatch(l -> l.delivree() > 0)) {
            throw new TransitionInterditeException(
                    "Une partie de l'ordonnance a déjà été délivrée : elle ne peut plus être corrigée, annulez le reliquat");
        }
        if (lignes != null && lignes.stream().anyMatch(l -> l.engagee() > 0)) {
            throw new TransitionInterditeException(
                    "Une réservation en cours bloque des quantités : elle doit être annulée avant la correction");
        }
        Prescription nouvelle = new Prescription();
        nouvelle.id = UUID.randomUUID();
        nouvelle.medecinId = medecinId;
        nouvelle.patientId = patientId;
        nouvelle.statut = StatutPrescription.BROUILLON;
        nouvelle.origine = OrigineOrdonnance.ELECTRONIQUE;
        nouvelle.dateCreation = maintenant;
        nouvelle.remplaceId = id;
        statut = StatutPrescription.REMPLACEE;
        remplaceeParId = nouvelle.id;
        return nouvelle;
    }

    /** ORD-06 : vrai (et passe en EXPIREE) si la prescription émise a dépassé sa date. */
    public boolean expirerSiDepassee(LocalDate aujourdHui) {
        if (statut == StatutPrescription.EMISE && dateExpiration != null && aujourdHui.isAfter(dateExpiration)) {
            statut = StatutPrescription.EXPIREE;
            return true;
        }
        return false;
    }

    /** ORD-07 : l'état « délivrée » est calculé à partir des lignes, jamais saisi. */
    public EtatPrescription etat(List<LignePrescription> lignes) {
        return switch (statut) {
            case BROUILLON -> EtatPrescription.BROUILLON;
            case ANNULEE -> EtatPrescription.ANNULEE;
            case EXPIREE -> EtatPrescription.EXPIREE;
            case REMPLACEE -> EtatPrescription.REMPLACEE;
            case EMISE -> {
                if (lignes == null || lignes.isEmpty() || lignes.stream().allMatch(l -> l.delivree() == 0)) {
                    yield EtatPrescription.EMISE;
                }
                yield lignes.stream().allMatch(LignePrescription::estTotalementDelivree)
                        ? EtatPrescription.TOTALEMENT_DELIVREE
                        : EtatPrescription.PARTIELLEMENT_DELIVREE;
            }
        };
    }

    /**
     * Empreinte SHA-256 du contenu prescrit (identité, dates, lignes) : signature technique qui
     * permet de détecter toute modification ultérieure. Les quantités engagées ou délivrées n'en
     * font pas partie, puisqu'elles évoluent normalement.
     */
    public String calculerEmpreinte(List<LignePrescription> lignes) {
        StringBuilder contenu = new StringBuilder()
                .append("id=").append(id)
                .append(";code=").append(code)
                .append(";medecin=").append(medecinId)
                .append(";patient=").append(patientId)
                .append(";emission=").append(dateEmission)
                .append(";expiration=").append(dateExpiration)
                .append('\n');
        lignes.stream()
                .sorted(Comparator.comparing(LignePrescription::getOrdre, Comparator.nullsLast(Comparator.naturalOrder())))
                .forEach(l -> contenu.append(l.getOrdre()).append('|')
                        .append(l.getReferentielId()).append('|')
                        .append(l.getDenomination()).append('|')
                        .append(l.getForme()).append('|')
                        .append(l.getDosage()).append('|')
                        .append(l.getPosologie()).append('|')
                        .append(l.getDuree()).append('|')
                        .append(l.getQuantitePrescrite()).append('|')
                        .append(l.getUnite()).append('\n'));
        return Empreinte.sha256(contenu.toString());
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public Long getMedecinId() {
        return medecinId;
    }

    public void setMedecinId(Long medecinId) {
        this.medecinId = medecinId;
    }

    public Long getPatientId() {
        return patientId;
    }

    public void setPatientId(Long patientId) {
        this.patientId = patientId;
    }

    public StatutPrescription getStatut() {
        return statut;
    }

    public void setStatut(StatutPrescription statut) {
        this.statut = statut;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public void setDateCreation(LocalDateTime dateCreation) {
        this.dateCreation = dateCreation;
    }

    public LocalDateTime getDateEmission() {
        return dateEmission;
    }

    public void setDateEmission(LocalDateTime dateEmission) {
        this.dateEmission = dateEmission;
    }

    public LocalDate getDateExpiration() {
        return dateExpiration;
    }

    public void setDateExpiration(LocalDate dateExpiration) {
        this.dateExpiration = dateExpiration;
    }

    public String getEmpreinte() {
        return empreinte;
    }

    public void setEmpreinte(String empreinte) {
        this.empreinte = empreinte;
    }

    public String getMotifAnnulation() {
        return motifAnnulation;
    }

    public void setMotifAnnulation(String motifAnnulation) {
        this.motifAnnulation = motifAnnulation;
    }

    /** Mention légale affichée avec l'ordonnance, selon son origine (vide pour un brouillon). */
    public String mention() {
        if (estBrouillon()) {
            return null;
        }
        return estNumerisee() ? MENTION_NUMERISEE : MENTION_SIGNATURE;
    }

    public OrigineOrdonnance getOrigine() {
        return origine;
    }

    public void setOrigine(OrigineOrdonnance origine) {
        this.origine = origine;
    }

    public UUID getRemplaceId() {
        return remplaceId;
    }

    public void setRemplaceId(UUID remplaceId) {
        this.remplaceId = remplaceId;
    }

    public UUID getRemplaceeParId() {
        return remplaceeParId;
    }

    public void setRemplaceeParId(UUID remplaceeParId) {
        this.remplaceeParId = remplaceeParId;
    }

    public Long getOrdonnancePapierId() {
        return ordonnancePapierId;
    }

    public void setOrdonnancePapierId(Long ordonnancePapierId) {
        this.ordonnancePapierId = ordonnancePapierId;
    }

    public Long getTranscripteurId() {
        return transcripteurId;
    }

    public void setTranscripteurId(Long transcripteurId) {
        this.transcripteurId = transcripteurId;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
