package com.yowyob.proxymedoc.domain.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import com.yowyob.proxymedoc.domain.model.PrescriptionCloturee;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import com.yowyob.proxymedoc.domain.model.evenement.Evenement;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.AgrementDecide;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.EffacementDemande;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.EffacementRefuse;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.SignalementRecu;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.SignalementTraite;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.AlerteDisponibiliteDeclenchee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.GardeDecidee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.GardeDemandee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.HabilitationDecidee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.HabilitationDemandee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.MessageRecu;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnanceDelivree;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnanceEmise;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnancePapierChangee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnancePartagee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PartageRevoque;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PersonnelInvite;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PersonnelRejoint;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PersonnelRetire;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PharmacieInscrite;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PharmacieModifiee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.ReservationChangee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.StockAlerte;
import com.yowyob.proxymedoc.domain.model.evenement.NotificationPrevue;

/**
 * NOT-01 : qui est prévenu de quel événement, et avec quel texte. Les textes sont <b>neutres</b> :
 * un numéro ou un code, jamais le nom d'un médicament, un diagnostic ni le motif d'un refus de
 * soins (le patient le lit dans la réservation ou l'ordonnance elle-même). Fonction pure, testée
 * événement par événement.
 */
public final class MessagesNeutres {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH'h'mm");

    private MessagesNeutres() {
    }

    /** Les notifications d'un événement ; aucune pour un événement qui ne concerne pas le bloc 5. */
    public static List<NotificationPrevue> pour(Evenement evenement) {
        return switch (evenement) {
            case ReservationChangee e -> reservation(e);
            case OrdonnancePapierChangee e -> ordonnancePapier(e);
            case OrdonnanceEmise e -> List.of(compte(e.patientId(), TypeNotification.ORDONNANCE, e.transcrite()
                    ? "Votre ordonnance papier a été transcrite par l'officine (" + e.code() + ")."
                    : "Une ordonnance (" + e.code() + ") a été émise pour vous."));
            case OrdonnancePartagee e -> List.of(officine(e.pharmacieId(), TypeNotification.ORDONNANCE,
                    "Une ordonnance (" + e.code() + ") vous a été transmise."));
            case PartageRevoque e -> List.of(officine(e.pharmacieId(), TypeNotification.ORDONNANCE,
                    "L'ordonnance " + e.code() + " ne vous est plus transmise."));
            case OrdonnanceDelivree e -> List.of(compte(e.medecinId(), TypeNotification.ORDONNANCE,
                    "L'ordonnance " + e.code() + " a été entièrement délivrée."));
            case PrescriptionCloturee e -> cloture(e);
            case StockAlerte e -> List.of(officine(e.pharmacieId(), TypeNotification.RUPTURE_STOCK, e.rupture()
                    ? "Rupture de stock sur l'offre n°" + e.stockId() + " : plus aucune unité disponible."
                    : "Stock bas sur l'offre n°" + e.stockId() + " : " + e.disponible() + " disponible(s), seuil "
                            + e.seuil() + "."));
            case AlerteDisponibiliteDeclenchee e -> List.of(compte(e.patientId(), TypeNotification.DISPONIBILITE,
                    "Un produit que vous suivez est de nouveau disponible près de vous (alerte n°" + e.alerteId()
                            + "). Ouvrez l'alerte pour voir l'officine."));
            case PharmacieInscrite e -> List.of(admins(TypeNotification.COMPTE,
                    "Nouvelle demande d'ouverture d'officine : « " + e.nom() + " »"
                            + (e.ville() != null ? " (" + e.ville() + ")" : "")
                            + (e.demandeur() != null ? ", par " + e.demandeur() : "") + "."));
            case PharmacieModifiee e -> List.of(admins(TypeNotification.COMPTE, modification(e)));
            case AgrementDecide e -> agrement(e);
            case EffacementDemande e -> List.of(admins(TypeNotification.ADMIN,
                    "Nouvelle demande d'effacement de données n°" + e.demandeId() + " à examiner."));
            case EffacementRefuse e -> List.of(compte(e.patientId(), TypeNotification.COMPTE,
                    "Votre demande d'effacement n°" + e.demandeId() + " a été refusée. Ouvrez-la pour connaître le motif."));
            case SignalementRecu e -> List.of(officine(e.pharmacieId(), TypeNotification.SIGNALEMENT,
                    "Nouveau signalement n°" + e.signalementId() + " à traiter."));
            case SignalementTraite e -> List.of(compte(e.patientId(), TypeNotification.SIGNALEMENT,
                    "L'officine a répondu à votre signalement n°" + e.signalementId() + "."));
            case HabilitationDemandee e -> List.of(admins(TypeNotification.COMPTE,
                    "Nouvelle demande d'habilitation " + libelle(e.type()) + " de " + e.demandeur()
                            + " (n° " + e.numero() + ") à examiner."));
            case HabilitationDecidee e -> List.of(compte(e.utilisateurId(), TypeNotification.COMPTE, habilitation(e)));
            case PersonnelInvite e -> List.of(compte(e.utilisateurId(), TypeNotification.COMPTE,
                    "Vous êtes invité à rejoindre " + nom(e.nomPharmacie(), "une officine") + " comme "
                            + libelle(e.role()) + ". Acceptez l'invitation depuis votre compte."));
            case PersonnelRejoint e -> List.of(officine(e.pharmacieId(), TypeNotification.COMPTE,
                    e.nom() + " a rejoint le personnel comme " + libelle(e.role())));
            case PersonnelRetire e -> List.of(compte(e.utilisateurId(), TypeNotification.COMPTE,
                    "Vous ne faites plus partie du personnel de " + nom(e.nomPharmacie(), "l'officine")));
            case GardeDemandee e -> List.of(admins(TypeNotification.ADMIN,
                    "Garde à valider : " + e.nomPharmacie() + " du " + DATE_HEURE.format(e.debut()) + " au "
                            + DATE_HEURE.format(e.fin())));
            case GardeDecidee e -> List.of(officine(e.pharmacieId(), TypeNotification.COMPTE,
                    "Votre garde du " + DATE_HEURE.format(e.debut()) + " au " + DATE_HEURE.format(e.fin())
                            + (e.validee() ? " est validée" : " est refusée : " + e.motif())));
            case MessageRecu e -> List.of(e.versOfficine()
                    ? officine(e.pharmacieId(), TypeNotification.MESSAGE,
                            "Nouveau message du patient sur la réservation n°" + e.reservationId() + ".")
                    : compte(e.patientId(), TypeNotification.MESSAGE,
                            "Nouveau message de l'officine sur votre réservation n°" + e.reservationId() + "."));
            default -> List.of();
        };
    }

    private static List<NotificationPrevue> reservation(ReservationChangee e) {
        String n = "n°" + e.reservationId();
        return switch (e.statut()) {
            case EN_ATTENTE -> List.of(officine(e.pharmacieId(), TypeNotification.RESERVATION,
                    "Nouvelle demande de réservation " + n + avant(e.retraitAvant()) + "."));
            case VALIDE -> List.of(compte(e.patientId(), TypeNotification.RESERVATION,
                    "Votre réservation " + n + " est acceptée" + avant(e.retraitAvant()) + "."));
            case REFUSEE -> List.of(compte(e.patientId(), TypeNotification.RESERVATION,
                    "Votre réservation " + n + " a été refusée. Ouvrez-la pour connaître le motif."));
            case ANNULEE -> List.of(officine(e.pharmacieId(), TypeNotification.RESERVATION,
                    "La réservation " + n + " a été annulée par le patient."));
            case EXPIREE -> List.of(compte(e.patientId(), TypeNotification.RESERVATION,
                    "Votre réservation " + n + " a expiré : le délai de retrait est dépassé. Vous pouvez réserver à nouveau."));
            case RETIREE -> List.of();
            case EN_PREPARATION -> List.of();
            case PRETE -> List.of(compte(e.patientId(), TypeNotification.RESERVATION,
                    "Votre réservation " + n + " est prête : retirez-la dans les 2 heures."));
        };
    }

    private static List<NotificationPrevue> ordonnancePapier(OrdonnancePapierChangee e) {
        String n = "n°" + e.ordonnanceId();
        return switch (e.statut()) {
            case EN_ATTENTE -> List.of(officine(e.pharmacieId(), TypeNotification.ORDONNANCE,
                    "Nouvelle ordonnance papier " + n + " reçue."));
            case VALIDEE -> List.of(compte(e.patientId(), TypeNotification.ORDONNANCE,
                    "Votre ordonnance " + n + " a été acceptée par l'officine."));
            case PRETE -> List.of(compte(e.patientId(), TypeNotification.ORDONNANCE,
                    "Votre ordonnance " + n + " est prête à retirer."));
            case REFUSEE -> List.of(compte(e.patientId(), TypeNotification.ORDONNANCE,
                    "Votre ordonnance " + n + " a été refusée. Ouvrez-la pour connaître le motif."));
            case ANNULEE -> List.of(officine(e.pharmacieId(), TypeNotification.ORDONNANCE,
                    "L'ordonnance " + n + " a été annulée par le patient."));
        };
    }

    private static List<NotificationPrevue> cloture(PrescriptionCloturee e) {
        String quoi = switch (e.statut()) {
            case ANNULEE -> "a été annulée par le prescripteur";
            case REMPLACEE -> "a été corrigée par le prescripteur";
            case EXPIREE -> "a expiré";
            default -> null;
        };
        if (quoi == null) {
            return List.of();
        }
        List<NotificationPrevue> liste = new ArrayList<>();
        if (e.patientId() != null) {
            liste.add(compte(e.patientId(), TypeNotification.ORDONNANCE, "Votre ordonnance " + e.code() + " " + quoi + "."));
        }
        if (e.pharmacieId() != null) {
            liste.add(officine(e.pharmacieId(), TypeNotification.ORDONNANCE,
                    "L'ordonnance " + e.code() + " " + quoi + " : elle ne peut plus être servie."));
        }
        return liste;
    }

    private static List<NotificationPrevue> agrement(AgrementDecide e) {
        String nom = "« " + e.nomPharmacie() + " »";
        String suffixe = e.motif() == null ? "" : " Motif : " + e.motif();
        String message = switch (e.decision()) {
            case VALIDER -> "Votre pharmacie " + nom + " a été validée : elle est désormais visible des patients.";
            case ROUVRIR -> "Votre pharmacie " + nom + " est rouverte : elle est de nouveau visible des patients.";
            case SUSPENDRE -> "Votre pharmacie " + nom + " a été suspendue : elle n'apparaît plus aux patients"
                    + " et ne reçoit plus de demandes." + suffixe;
            case REJETER -> "Votre demande d'inscription pour " + nom + " a été rejetée." + suffixe;
        };
        List<NotificationPrevue> liste = new ArrayList<>();
        liste.add(officine(e.pharmacieId(), TypeNotification.COMPTE, message));
        if (e.demandeurId() != null) {
            // Doublon avec le personnel éliminé à l'envoi : un compte n'est prévenu qu'une fois.
            liste.add(compte(e.demandeurId(), TypeNotification.COMPTE, message));
        }
        return liste;
    }

    private static String modification(PharmacieModifiee e) {
        boolean nomChange = e.nouveauNom() != null && !e.nouveauNom().equals(e.ancienNom());
        String quoi = nomChange && e.licenceChangee() ? "son nom et son numéro de licence"
                : nomChange ? "son nom (désormais « " + e.nouveauNom() + " »)" : "son numéro de licence";
        return "La pharmacie « " + e.ancienNom() + " » a modifié " + quoi + ". Vérifiez si nécessaire.";
    }

    private static String habilitation(HabilitationDecidee e) {
        String quoi = libelle(e.type());
        return switch (e.statut()) {
            case VALIDEE -> "Votre habilitation " + quoi + (e.reactivation() ? " est réactivée" : " est validée")
                    + (e.expiration() != null ? " jusqu'au " + DATE.format(e.expiration()) : "") + ".";
            case REJETEE -> "Votre demande d'habilitation " + quoi + " est refusée : " + e.motif()
                    + ". Vous pouvez déposer une nouvelle demande.";
            case SUSPENDUE -> "Votre habilitation " + quoi + " est suspendue : " + e.motif()
                    + (e.type() == TypeHabilitation.MEDECIN
                            ? ". Vous ne pouvez plus émettre d'ordonnance."
                            : ". Vous ne pouvez plus délivrer.");
            case EXPIREE -> "Votre habilitation " + quoi + " a expiré.";
            case DEMANDEE -> "Votre demande d'habilitation " + quoi + " est enregistrée.";
        };
    }

    private static String avant(LocalDate date) {
        return date == null ? "" : " (à retirer avant le " + DATE.format(date) + ")";
    }

    private static String nom(String nom, String defaut) {
        return nom == null || nom.isBlank() ? defaut : nom;
    }

    static String libelle(TypeHabilitation type) {
        return type == TypeHabilitation.MEDECIN ? "de médecin prescripteur" : "de pharmacien titulaire";
    }

    static String libelle(RoleOfficine role) {
        return role == RoleOfficine.TITULAIRE ? "pharmacien titulaire" : "préparateur";
    }

    private static NotificationPrevue compte(Long utilisateurId, TypeNotification type, String message) {
        return new NotificationPrevue(new Cible.Compte(utilisateurId), type, message);
    }

    private static NotificationPrevue officine(Long pharmacieId, TypeNotification type, String message) {
        return new NotificationPrevue(new Cible.Officine(pharmacieId), type, message);
    }

    private static NotificationPrevue admins(TypeNotification type, String message) {
        return new NotificationPrevue(new Cible.Admins(), type, message);
    }
}
