package com.yowyob.proxymedoc.domain.model.evenement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import com.yowyob.proxymedoc.domain.model.PrescriptionCloturee;
import com.yowyob.proxymedoc.domain.model.RoleOfficine;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import com.yowyob.proxymedoc.domain.model.StatutOrdonnance;
import com.yowyob.proxymedoc.domain.model.StatutPrescription;
import com.yowyob.proxymedoc.domain.model.StatutReservation;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.*;

/** Un exemple de chaque événement du catalogue (au moins un par type de {@link Evenements#TYPES}). */
public final class EvenementsExemples {

    private EvenementsExemples() {
    }

    public static final LocalDate DATE = LocalDate.of(2027, 1, 15);
    public static final LocalDateTime DEBUT = LocalDateTime.of(2027, 1, 15, 20, 0);

    public static List<Evenement> tous() {
        return List.of(
                new ReservationChangee(42L, 1L, 10L, StatutReservation.EN_ATTENTE, DATE),
                new ReservationChangee(42L, 1L, 10L, StatutReservation.VALIDE, DATE),
                new ReservationChangee(42L, 1L, 10L, StatutReservation.REFUSEE, DATE),
                new ReservationChangee(42L, 1L, 10L, StatutReservation.ANNULEE, DATE),
                new ReservationChangee(42L, 1L, 10L, StatutReservation.EXPIREE, DATE),
                new OrdonnancePapierChangee(8L, 1L, 10L, StatutOrdonnance.EN_ATTENTE),
                new OrdonnancePapierChangee(8L, 1L, 10L, StatutOrdonnance.REFUSEE),
                new OrdonnanceEmise("ORD-2027-000042", 1L, false),
                new OrdonnancePartagee("ORD-2027-000042", 10L),
                new PartageRevoque("ORD-2027-000042", 10L),
                new OrdonnanceDelivree("ORD-2027-000042", 7L),
                new PrescriptionCloturee(UUID.randomUUID(), StatutPrescription.ANNULEE, 10L, "ORD-2027-000042", 1L),
                new StockAlerte(10L, 3L, false, 2, 5),
                new StockRevenu(10L, 3L, 5L),
                new AlerteDisponibiliteDeclenchee(12L, 1L, 10L),
                new PharmacieInscrite(10L, "Pharmacie du Lac", "Yaoundé", "Paul Mbarga"),
                new PharmacieModifiee(10L, "Pharmacie du Lac", "Pharmacie du Port", false),
                new AgrementDecide(10L, 1L, "Pharmacie du Lac", DecisionAgrement.SUSPENDRE, "Agrément expiré"),
                new HabilitationDemandee(4L, TypeHabilitation.MEDECIN, "Paul Medecin", "OMC-1"),
                new HabilitationDecidee(4L, 7L, TypeHabilitation.MEDECIN, StatutHabilitation.VALIDEE, false, null, DATE),
                new PersonnelInvite(5L, 10L, "Pharmacie du Lac", RoleOfficine.PREPARATEUR),
                new PersonnelRejoint(10L, "Awa Patient5", RoleOfficine.PREPARATEUR),
                new PersonnelRetire(5L, 10L, "Pharmacie du Lac"),
                new GardeDemandee(3L, 10L, "Pharmacie du Lac", DEBUT, DEBUT.plusHours(12)),
                new GardeDecidee(3L, 10L, DEBUT, DEBUT.plusHours(12), true, null),
                new MessageRecu(42L, 1L, 10L, true),
                new MessageRecu(42L, 1L, 10L, false),
                new EffacementDemande(6L),
                new EffacementRefuse(6L, 1L),
                new SignalementRecu(9L, 10L),
                new SignalementTraite(9L, 1L));
    }
}
