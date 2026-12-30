package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.domain.model.Pagination;
import java.util.List;
import java.util.Map;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase.OrdonnanceDetaillee;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.PrescriptionDetaillee;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase.ReservationDetaillee;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import com.yowyob.proxymedoc.domain.model.AlerteDisponibilite;
import com.yowyob.proxymedoc.domain.model.DemandeEffacement;
import com.yowyob.proxymedoc.domain.model.LigneRecu;
import com.yowyob.proxymedoc.domain.model.MessageReservation;
import com.yowyob.proxymedoc.domain.model.NotificationRecue;
import com.yowyob.proxymedoc.domain.model.Signalement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Bloc 7 — CNF-01 (export des données du patient) et CNF-02 (effacement). */
public interface ConformiteUseCase {

    /** Tout ce que ProxyMédoc garde sur le patient, rattaché à son compte. */
    record ExportPatient(Utilisateur profil, List<PrescriptionDetaillee> ordonnances,
                         List<OrdonnanceDetaillee> ordonnancesPapier, List<ReservationDetaillee> reservations,
                         Map<Long, List<MessageReservation>> messages, List<AlerteDisponibilite> alertes,
                         List<Signalement> signalements, List<DemandeEffacement> effacements,
                         List<NotificationRecue> notifications, List<LigneRecu> recus) {
    }

    /** CNF-01 : réservé au patient, sur ses propres données. */
    Mono<ExportPatient> exporter(Lecteur patient);

    /** CNF-02 : 409 si une demande est déjà en attente. */
    Mono<DemandeEffacement> demanderEffacement(Utilisateur patient, String motif);

    /** Les demandes du patient (pour suivre la décision et lire son motif). */
    Mono<List<DemandeEffacement>> mesEffacements(Utilisateur patient);

    /** Admin : statut null = toutes ; les plus anciennes d'abord. */
    Mono<Page<DemandeEffacement>> effacements(Utilisateur admin, String statut, Pagination pagination);

    /**
     * Admin : décision motivée. Acceptée, le compte est anonymisé dans la même transaction ; ce qui
     * doit être conservé l'est (ordonnances, réservations, reçus). 409 si déjà décidée.
     */
    Mono<DemandeEffacement> decider(Utilisateur admin, Long id, String decision, String motif);
}
