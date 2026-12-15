package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.RechercheRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import reactor.core.publisher.Mono;

@Service
public class StatistiquesService implements StatistiquesUseCase {

    private final UtilisateurRepositoryPort utilisateurs;
    private final PharmacieRepositoryPort pharmacies;
    private final ReservationRepositoryPort reservations;
    private final RechercheRepositoryPort recherches;

    public StatistiquesService(UtilisateurRepositoryPort utilisateurs, PharmacieRepositoryPort pharmacies,
                               ReservationRepositoryPort reservations, RechercheRepositoryPort recherches) {
        this.utilisateurs = utilisateurs;
        this.pharmacies = pharmacies;
        this.reservations = reservations;
        this.recherches = recherches;
    }

    /** « patients » et « searches30d » sont lus par la page admin du frontend. */
    @Override
    public Mono<Map<String, Object>> statistiques() {
        Mono<Map<String, Object>> parStatut = Mono.zip(
                        pharmacies.count(),
                        pharmacies.countByStatut(StatutPharmacie.EN_ATTENTE),
                        pharmacies.countByStatut(StatutPharmacie.VALIDEE),
                        pharmacies.countByStatut(StatutPharmacie.SUSPENDUE),
                        pharmacies.countByStatut(StatutPharmacie.REJETEE))
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("total", t.getT1());
                    m.put("enAttente", t.getT2());
                    m.put("validees", t.getT3());
                    m.put("suspendues", t.getT4());
                    m.put("rejetees", t.getT5());
                    return m;
                });
        return Mono.zip(
                        utilisateurs.countByRole(Role.PATIENT),
                        utilisateurs.countByRole(Role.PHARMACIE),
                        parStatut,
                        recherches.countByDateRechercheAfter(LocalDateTime.now().minusDays(30)),
                        reservations.countByDateReservationAfter(LocalDate.now().minusDays(30)))
                .map(t -> {
                    Map<String, Object> stats = new LinkedHashMap<>();
                    stats.put("patients", t.getT1());
                    stats.put("pharmaciens", t.getT2());
                    stats.put("pharmacies", t.getT3());
                    stats.put("searches30d", t.getT4());
                    stats.put("reservations30d", t.getT5());
                    return stats;
                });
    }
}
