package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * Réservation d'un médicament par un patient. Cycle de vie :
 * <pre>
 *   EN_ATTENTE ──(pharmacie)──► VALIDE
 *       │  └────(pharmacie)──► REFUSEE (motif requis)
 *       └─(patient, aussi depuis VALIDE)──► ANNULEE
 *   VALIDE ──(pharmacie, au retrait au comptoir)──► RETIREE
 *   EN_ATTENTE / VALIDE dont la date d'expiration est passée ──(tâche planifiée)──► EXPIREE
 * </pre>
 */
public class Reservation {
    private java.util.UUID prescriptionId;

    public java.util.UUID getPrescriptionId() { return prescriptionId; }
    public void setPrescriptionId(java.util.UUID prescriptionId) { this.prescriptionId = prescriptionId; }
    private Long id;
    private Long patientId;
    private Long medicamentId;
    private Long pharmacieId;
    /** Nombre de boîtes réservées. */
    private Integer quantite;
    private LocalDate dateReservation;
    private LocalDate dateExpiration;
    private StatutReservation statut;
    private String motifRefus;

    public static final int DUREE_PAR_DEFAUT_JOURS = 7;
    public static final int DUREE_MAX_JOURS = 30;
    public static final int QUANTITE_MAX = 100;
    public static final Set<StatutReservation> ACTIVES = Set.of(StatutReservation.EN_ATTENTE, StatutReservation.VALIDE,
            StatutReservation.EN_PREPARATION, StatutReservation.PRETE);

    /**
     * Nouvelle réservation de {@code quantite} boîtes (1 par défaut) : le stock disponible doit
     * les couvrir, et l'expiration doit tomber entre aujourd'hui et 30 jours (7 par défaut).
     */
    public static Reservation creer(Long patientId, Medicament medicament, Long pharmacieId, int disponible,
                                    Integer quantite, LocalDate dateExpiration) {
        int qte = quantite == null ? 1 : quantite;
        if (qte < 1) {
            throw new IllegalArgumentException("La quantité doit être au moins 1");
        }
        if (qte > QUANTITE_MAX) {
            throw new IllegalArgumentException("La quantité ne peut pas dépasser " + QUANTITE_MAX);
        }
        if (disponible <= 0) {
            throw new IllegalArgumentException(medicament.getDenomination() + " n'est pas disponible dans cette pharmacie");
        }
        if (disponible < qte) {
            throw new IllegalArgumentException("Seulement " + disponible + " boîte(s) de " + medicament.getDenomination()
                    + " disponible(s) dans cette pharmacie");
        }
        LocalDate today = LocalDate.now();
        LocalDate expiration = dateExpiration != null ? dateExpiration : today.plusDays(DUREE_PAR_DEFAUT_JOURS);
        if (expiration.isBefore(today) || expiration.isAfter(today.plusDays(DUREE_MAX_JOURS))) {
            throw new IllegalArgumentException("La date d'expiration doit être comprise entre aujourd'hui et "
                    + DUREE_MAX_JOURS + " jours");
        }
        Reservation r = new Reservation();
        r.patientId = patientId;
        r.medicamentId = medicament.getId();
        r.pharmacieId = pharmacieId;
        r.quantite = qte;
        r.dateReservation = today;
        r.dateExpiration = expiration;
        r.statut = StatutReservation.EN_ATTENTE;
        return r;
    }

    public boolean estDuPatient(Utilisateur user) {
        return user != null && user.estPatient() && Objects.equals(patientId, user.getId());
    }

    public boolean estDeLaPharmacieDe(Utilisateur user) {
        return user != null && user.gere(pharmacieId);
    }

    /** Visible par son patient, la pharmacie concernée et l'admin. */
    public boolean estVisiblePar(Utilisateur user) {
        return user != null && (user.estAdmin() || estDuPatient(user) || estDeLaPharmacieDe(user));
    }

    /** Pharmacie : confirmer (VALIDE), refuser (motif requis) ou enregistrer le retrait (RETIREE). Patient : annuler. */
    public void changerStatut(Utilisateur acteur, StatutReservation nouveau, String motif) {
        switch (nouveau) {
            case ANNULEE -> {
                if (!estDuPatient(acteur)) {
                    throw new AccesRefuseException("Seul le patient peut annuler sa réservation");
                }
                if (statut != StatutReservation.EN_ATTENTE && statut != StatutReservation.VALIDE) {
                    throw new TransitionInterditeException("Une réservation " + statut + " ne peut plus être annulée");
                }
            }
            case VALIDE, REFUSEE -> {
                if (!estDeLaPharmacieDe(acteur)) {
                    throw new AccesRefuseException("Seule la pharmacie concernée peut traiter la réservation");
                }
                if (statut != StatutReservation.EN_ATTENTE) {
                    throw new TransitionInterditeException("Transition " + statut + " → " + nouveau + " non autorisée");
                }
                if (nouveau == StatutReservation.REFUSEE && (motif == null || motif.isBlank())) {
                    throw new IllegalArgumentException("Le motif du refus est requis");
                }
            }
            case EN_PREPARATION, PRETE -> {
                if (!estDeLaPharmacieDe(acteur)) {
                    throw new AccesRefuseException("Seule la pharmacie concernée peut préparer la réservation");
                }
                StatutReservation attendu = nouveau == StatutReservation.PRETE
                        ? StatutReservation.EN_PREPARATION : StatutReservation.VALIDE;
                if (statut != attendu) {
                    throw new TransitionInterditeException("Transition " + statut + " → " + nouveau + " non autorisée");
                }
            }
            case RETIREE -> {
                if (!estDeLaPharmacieDe(acteur)) {
                    throw new AccesRefuseException("Seule la pharmacie concernée peut enregistrer le retrait");
                }
                if (statut != StatutReservation.VALIDE && statut != StatutReservation.PRETE) {
                    throw new TransitionInterditeException("Seule une réservation VALIDE peut être retirée (statut actuel : "
                            + statut + ")");
                }
            }
            default -> throw new TransitionInterditeException("Statut " + nouveau + " non modifiable manuellement");
        }
        statut = nouveau;
        if (nouveau == StatutReservation.REFUSEE) {
            motifRefus = motif.trim();
        }
    }

    /** Vrai (et passe en EXPIREE) si la réservation est encore active mais que sa date est dépassée. */
    public boolean expirerSiDepassee(LocalDate aujourdHui) {
        if (ACTIVES.contains(statut) && dateExpiration != null && dateExpiration.isBefore(aujourdHui)) {
            statut = StatutReservation.EXPIREE;
            return true;
        }
        return false;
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

    public Integer getQuantite() {
        return quantite;
    }

    public void setQuantite(Integer quantite) {
        this.quantite = quantite;
    }

    public LocalDate getDateReservation() {
        return dateReservation;
    }

    public void setDateReservation(LocalDate dateReservation) {
        this.dateReservation = dateReservation;
    }

    public LocalDate getDateExpiration() {
        return dateExpiration;
    }

    public void setDateExpiration(LocalDate dateExpiration) {
        this.dateExpiration = dateExpiration;
    }

    public StatutReservation getStatut() {
        return statut;
    }

    public void setStatut(StatutReservation statut) {
        this.statut = statut;
    }

    public String getMotifRefus() {
        return motifRefus;
    }

    public void setMotifRefus(String motifRefus) {
        this.motifRefus = motifRefus;
    }
}
