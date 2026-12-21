package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * IDN-04 / IDN-05 : habilitation professionnelle d'un médecin ou d'un pharmacien titulaire.
 *
 * <pre>
 *   DEMANDEE ──valider (date d'expiration)──► VALIDEE ──suspendre (motif)──► SUSPENDUE ──réactiver──► VALIDEE
 *       └──rejeter (motif)──► REJETEE          └── date d'expiration passée ──► EXPIREE
 * </pre>
 *
 * Seule une habilitation VALIDEE et non expirée autorise à prescrire (ou à délivrer) : une
 * suspension ou une expiration bloque immédiatement, car elle est relue à chaque action.
 */
public class Habilitation {

    public static final int NUMERO_MAX = 100;
    public static final int MOTIF_MAX = 255;
    public static final int PIECES_MAX = 3;

    private Long id;
    private Long utilisateurId;
    private TypeHabilitation type;
    private String numero;
    /** Références des pièces justificatives, une par ligne (stockage privé). */
    private String pieces;
    private StatutHabilitation statut;
    private String motif;
    private LocalDate dateExpiration;
    private LocalDateTime dateDemande;
    private LocalDateTime dateDecision;
    private Long decidePar;

    /**
     * Nouvelle demande. Le type doit correspondre au rôle du compte (un médecin ne demande pas une
     * habilitation de pharmacien) ; null = celui du rôle.
     */
    public static Habilitation demander(Utilisateur demandeur, TypeHabilitation type, String numero,
                                        List<String> references, LocalDateTime maintenant) {
        if (demandeur.getRole() == Role.PHARMACIE && !demandeur.estTitulaire()) {
            throw new com.yowyob.proxymedoc.domain.exception.AccesRefuseException(
                    "Un préparateur ne demande pas d'habilitation de pharmacien titulaire");
        }
        TypeHabilitation attendu = TypeHabilitation.pourRole(demandeur.getRole())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Seuls les médecins et les pharmaciens titulaires demandent une habilitation"));
        if (type != null && type != attendu) {
            throw new IllegalArgumentException("Votre compte ne peut demander qu'une habilitation " + attendu.name());
        }
        String n = numero == null ? "" : numero.trim();
        if (n.isEmpty()) {
            throw new IllegalArgumentException("Le numéro d'inscription à l'Ordre est requis");
        }
        if (n.length() > NUMERO_MAX) {
            throw new IllegalArgumentException("Le numéro ne doit pas dépasser " + NUMERO_MAX + " caractères");
        }
        if (references == null || references.isEmpty()) {
            throw new IllegalArgumentException("Joignez au moins une pièce justificative (PDF, JPG ou PNG)");
        }
        if (references.size() > PIECES_MAX) {
            throw new IllegalArgumentException("Au plus " + PIECES_MAX + " pièces justificatives");
        }
        Habilitation h = new Habilitation();
        h.utilisateurId = demandeur.getId();
        h.type = attendu;
        h.numero = n;
        h.pieces = String.join("\n", references);
        h.statut = StatutHabilitation.DEMANDEE;
        h.dateDemande = maintenant;
        return h;
    }

    /** Statut réel à cette date : une habilitation validée ou suspendue dont la date est passée est expirée. */
    public StatutHabilitation statutEffectif(LocalDate aujourdHui) {
        if ((statut == StatutHabilitation.VALIDEE || statut == StatutHabilitation.SUSPENDUE)
                && dateExpiration != null && dateExpiration.isBefore(aujourdHui)) {
            return StatutHabilitation.EXPIREE;
        }
        return statut;
    }

    /** Valide le jour même de son expiration, plus le lendemain. */
    public boolean estValide(LocalDate aujourdHui) {
        return statutEffectif(aujourdHui) == StatutHabilitation.VALIDEE;
    }

    /** Une demande en cours empêche d'en déposer une autre du même type. */
    public boolean estEnCours(LocalDate aujourdHui) {
        StatutHabilitation s = statutEffectif(aujourdHui);
        return s == StatutHabilitation.DEMANDEE || s == StatutHabilitation.VALIDEE || s == StatutHabilitation.SUSPENDUE;
    }

    public List<String> references() {
        return pieces == null || pieces.isBlank() ? List.of() : Arrays.stream(pieces.split("\n")).toList();
    }

    /** Vérifie que la validation est possible ; la date d'expiration doit être future. */
    public void verifierValidable(LocalDate dateExpiration, LocalDate aujourdHui) {
        exiger(StatutHabilitation.DEMANDEE, aujourdHui, "valider");
        if (dateExpiration == null) {
            throw new IllegalArgumentException("La date d'expiration de l'habilitation est requise (AAAA-MM-JJ)");
        }
        if (!dateExpiration.isAfter(aujourdHui)) {
            throw new IllegalArgumentException("La date d'expiration doit être dans le futur");
        }
    }

    public void verifierRejetable(LocalDate aujourdHui) {
        exiger(StatutHabilitation.DEMANDEE, aujourdHui, "rejeter");
    }

    public void verifierSuspendable(LocalDate aujourdHui) {
        exiger(StatutHabilitation.VALIDEE, aujourdHui, "suspendre");
    }

    /** Une habilitation expirée pendant sa suspension ne se réactive pas : il faut une nouvelle demande. */
    public void verifierReactivable(LocalDate aujourdHui) {
        exiger(StatutHabilitation.SUSPENDUE, aujourdHui, "réactiver");
    }

    private void exiger(StatutHabilitation attendu, LocalDate aujourdHui, String verbe) {
        StatutHabilitation actuel = statutEffectif(aujourdHui);
        if (actuel != attendu) {
            throw new TransitionInterditeException("Impossible de " + verbe + " une habilitation " + actuel.name());
        }
    }

    public static String verifierMotif(String motif) {
        String m = motif == null ? "" : motif.trim();
        if (m.isEmpty()) {
            throw new IllegalArgumentException("Le motif est requis");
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

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    public void setUtilisateurId(Long utilisateurId) {
        this.utilisateurId = utilisateurId;
    }

    public TypeHabilitation getType() {
        return type;
    }

    public void setType(TypeHabilitation type) {
        this.type = type;
    }

    public String getNumero() {
        return numero;
    }

    public void setNumero(String numero) {
        this.numero = numero;
    }

    public String getPieces() {
        return pieces;
    }

    public void setPieces(String pieces) {
        this.pieces = pieces;
    }

    public StatutHabilitation getStatut() {
        return statut;
    }

    public void setStatut(StatutHabilitation statut) {
        this.statut = statut;
    }

    public String getMotif() {
        return motif;
    }

    public void setMotif(String motif) {
        this.motif = motif;
    }

    public LocalDate getDateExpiration() {
        return dateExpiration;
    }

    public void setDateExpiration(LocalDate dateExpiration) {
        this.dateExpiration = dateExpiration;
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

    public Long getDecidePar() {
        return decidePar;
    }

    public void setDecidePar(Long decidePar) {
        this.decidePar = decidePar;
    }
}
