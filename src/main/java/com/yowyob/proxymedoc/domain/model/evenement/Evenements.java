package com.yowyob.proxymedoc.domain.model.evenement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import com.yowyob.proxymedoc.domain.model.PrescriptionCloturee;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import com.yowyob.proxymedoc.domain.model.StatutOrdonnance;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;

/**
 * NOT-01 : catalogue des événements métier qu'un bloc publie (port {@code EvenementsPort}) au lieu
 * d'appeler les autres blocs. Le bloc 5 en fait des notifications ; d'autres blocs peuvent s'y
 * abonner (ex. {@link PrescriptionCloturee} pour le bloc Réservation).
 *
 * <p>Règle de contenu : un événement ne porte que des identifiants, des codes, des statuts et des
 * dates, <b>jamais le libellé d'un produit ni une donnée clinique</b> (motif de refus d'une demande
 * de soins compris). Les noms d'officine ou de personne n'y figurent que pour les événements de
 * compte (agrément, personnel, habilitation), qui ne concernent pas la santé d'un patient.
 *
 * <p>Ajouter un événement : un record ici, et son entrée dans {@link #TYPES} (sinon la publication
 * échoue : l'outbox ne saurait pas le relire).
 */
public final class Evenements {

    private Evenements() {
    }

    // ------------------------------------------------------------------ Réservation (bloc 4)

    /**
     * Nouvelle demande ({@code EN_ATTENTE}) ou changement de statut d'une réservation.
     *
     * @param retraitAvant date limite de retrait (demande, acceptation, expiration)
     */
    public record ReservationChangee(Long reservationId, Long patientId, Long pharmacieId,
                                     StatutReservation statut, LocalDate retraitAvant) implements Evenement {
    }

    // ------------------------------------------------------------------ Ordonnances (bloc 3)

    /** Ordonnance papier déposée ({@code EN_ATTENTE}) ou dont le statut change. */
    public record OrdonnancePapierChangee(Long ordonnanceId, Long patientId, Long pharmacieId,
                                          StatutOrdonnance statut) implements Evenement {
    }

    /**
     * Prescription émise par un médecin, ou ordonnance papier transcrite par l'officine.
     *
     * @param code code d'affichage ({@code ORD-2026-000042})
     */
    public record OrdonnanceEmise(String code, Long patientId, boolean transcrite) implements Evenement {
    }

    /** Le patient transmet son ordonnance à une officine (PAR-01). */
    public record OrdonnancePartagee(String code, Long pharmacieId) implements Evenement {
    }

    /** Le patient retire ou transfère son partage (PAR-02) : l'ancienne officine perd l'accès. */
    public record PartageRevoque(String code, Long pharmacieId) implements Evenement {
    }

    /** Ordonnance entièrement délivrée : le prescripteur apprend « délivrée », sans détail (R057). */
    public record OrdonnanceDelivree(String code, Long medecinId) implements Evenement {
    }

    // ------------------------------------------------------------------ Stock (bloc 2)

    /**
     * Le disponible d'une offre vient de passer sous son seuil, ou à zéro (STK-03). Destinataire :
     * le personnel de cette officine uniquement.
     */
    public record StockAlerte(Long pharmacieId, Long stockId, boolean rupture, int disponible,
                              Integer seuil) implements Evenement {
    }

    /** Le disponible d'une offre active repasse de zéro à au moins un (NOT-04). */
    public record StockRevenu(Long pharmacieId, Long stockId, Long medicamentId) implements Evenement {
    }

    /**
     * Une alerte « de nouveau disponible » vient de se déclencher (NOT-04) : le patient est prévenu
     * une seule fois, sans le nom du produit (il le retrouve dans l'alerte).
     */
    public record AlerteDisponibiliteDeclenchee(Long alerteId, Long patientId, Long pharmacieId) implements Evenement {
    }

    // ------------------------------------------------------------------ Comptes, officines (bloc 1)

    /** Nouvelle officine ou demande d'ouverture à examiner par les administrateurs (PHA-01). */
    public record PharmacieInscrite(Long pharmacieId, String nom, String ville, String demandeur) implements Evenement {
    }

    /** Nom ou numéro de licence d'une officine modifié : les administrateurs vérifient. */
    public record PharmacieModifiee(Long pharmacieId, String ancienNom, String nouveauNom,
                                    boolean licenceChangee) implements Evenement {
    }

    /**
     * Décision d'agrément (PHA-02). Prévenus : le personnel de l'officine et le demandeur.
     *
     * @param motif motif administratif (rejet, suspension), ou {@code null}
     */
    public record AgrementDecide(Long pharmacieId, Long demandeurId, String nomPharmacie,
                                 DecisionAgrement decision, String motif) implements Evenement {
    }

    /** Demande d'habilitation à examiner (IDN-04). */
    public record HabilitationDemandee(Long habilitationId, TypeHabilitation type, String demandeur,
                                       String numero) implements Evenement {
    }

    /**
     * Décision sur une habilitation (IDN-05).
     *
     * @param reactivation {@code true} pour une réactivation (statut {@code VALIDEE})
     * @param motif motif du rejet ou de la suspension, sinon {@code null}
     */
    public record HabilitationDecidee(Long habilitationId, Long utilisateurId, TypeHabilitation type,
                                      StatutHabilitation statut, boolean reactivation, String motif,
                                      LocalDate expiration) implements Evenement {
    }

    /** Invitation à rejoindre le personnel d'une officine (IDN-06), si le compte existe déjà. */
    public record PersonnelInvite(Long utilisateurId, Long pharmacieId, String nomPharmacie,
                                  RoleOfficine role) implements Evenement {
    }

    /** Un membre accepte l'invitation : le personnel de l'officine est prévenu. */
    public record PersonnelRejoint(Long pharmacieId, String nom, RoleOfficine role) implements Evenement {
    }

    /** Un membre est retiré du personnel. */
    public record PersonnelRetire(Long utilisateurId, Long pharmacieId, String nomPharmacie) implements Evenement {
    }

    /** Période de garde demandée par une officine, à valider (PHA-04). */
    public record GardeDemandee(Long gardeId, Long pharmacieId, String nomPharmacie, LocalDateTime debut,
                                LocalDateTime fin) implements Evenement {
    }

    /** Garde validée ou refusée par l'administrateur. */
    public record GardeDecidee(Long gardeId, Long pharmacieId, LocalDateTime debut, LocalDateTime fin,
                               boolean validee, String motif) implements Evenement {
    }

    // ------------------------------------------------------------------ Messagerie (MSG-01)

    /**
     * Nouveau message sur une réservation : l'autre partie est prévenue, sans le texte.
     *
     * @param versOfficine {@code true} si le patient écrit à l'officine
     */
    public record MessageRecu(Long reservationId, Long patientId, Long pharmacieId,
                              boolean versOfficine) implements Evenement {
    }

    // ------------------------------------------------------------------ Conformité (bloc 7)

    /** CNF-02 : un patient demande l'effacement de ses données ; les administrateurs sont prévenus. */
    public record EffacementDemande(Long demandeId) implements Evenement {
    }

    /**
     * CNF-02 : demande refusée ; le patient lit le motif dans sa demande. Une demande acceptée ne
     * notifie pas : le compte est anonymisé et ne peut plus se connecter.
     */
    public record EffacementRefuse(Long demandeId, Long patientId) implements Evenement {
    }

    /** SIG-01 : nouveau signalement pour cette officine (sans l'identité du patient). */
    public record SignalementRecu(Long signalementId, Long pharmacieId) implements Evenement {
    }

    /** SIG-01 : l'officine a répondu ; le patient est prévenu, la réponse se lit dans le signalement. */
    public record SignalementTraite(Long signalementId, Long patientId) implements Evenement {
    }

    /** Tous les événements connus, pour relire l'outbox (le nom simple de la classe sert de type). */
    public static final List<Class<? extends Evenement>> TYPES = List.of(
            ReservationChangee.class,
            OrdonnancePapierChangee.class,
            OrdonnanceEmise.class,
            OrdonnancePartagee.class,
            PartageRevoque.class,
            OrdonnanceDelivree.class,
            PrescriptionCloturee.class,
            StockAlerte.class,
            StockRevenu.class,
            AlerteDisponibiliteDeclenchee.class,
            PharmacieInscrite.class,
            PharmacieModifiee.class,
            AgrementDecide.class,
            HabilitationDemandee.class,
            HabilitationDecidee.class,
            PersonnelInvite.class,
            PersonnelRejoint.class,
            PersonnelRetire.class,
            GardeDemandee.class,
            GardeDecidee.class,
            MessageRecu.class,
            EffacementDemande.class,
            EffacementRefuse.class,
            SignalementRecu.class,
            SignalementTraite.class);

    /** Type d'un événement tel qu'il est enregistré dans l'outbox. */
    public static String type(Evenement evenement) {
        return evenement.getClass().getSimpleName();
    }

    /** Classe d'un type enregistré, ou {@code null} si inconnu. */
    public static Class<? extends Evenement> classe(String type) {
        return TYPES.stream().filter(c -> c.getSimpleName().equals(type)).findFirst().orElse(null);
    }
}
