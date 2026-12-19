package com.yowyob.proxymedoc.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import com.yowyob.proxymedoc.domain.model.EtatOuverture;
import com.yowyob.proxymedoc.domain.model.Garde;
import com.yowyob.proxymedoc.domain.model.HoraireException;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import com.yowyob.proxymedoc.domain.model.StatutGarde;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Bloc 2 — PHA-04 (horaires, état ouvert/fermé) et PHA-03 (gardes validées par l'administration). */
public interface HorairesUseCase {

    /** gardes : à venir et en cours (public) ; toutes pour l'officine elle-même. */
    record Horaires(Long pharmacieId, List<PlageHoraire> semaine, List<HoraireException> exceptions, List<Garde> gardes,
                    EtatOuverture etat) {
    }

    record GardeDetaillee(Garde garde, String pharmacieNom) {
    }

    record ExceptionDemandee(LocalDate date, boolean fermee, LocalTime ouverture, LocalTime fermeture, String libelle) {
    }

    /** Officine validée uniquement (404 sinon). */
    Mono<Horaires> horairesPublics(Long pharmacieId);

    Mono<Horaires> mesHoraires(Utilisateur pharmacien);

    /** Remplace toute la semaine (liste vide = horaires non renseignés). */
    Mono<Horaires> definirSemaine(Utilisateur pharmacien, List<PlageHoraire> plages);

    /** Crée ou remplace l'exception de ce jour. */
    Mono<HoraireException> definirException(Utilisateur pharmacien, ExceptionDemandee exception);

    Mono<Void> supprimerException(Utilisateur pharmacien, Long id);

    Mono<Garde> demanderGarde(Utilisateur pharmacien, LocalDateTime debut, LocalDateTime fin);

    Mono<List<Garde>> mesGardes(Utilisateur pharmacien);

    Mono<Garde> annulerGarde(Utilisateur pharmacien, Long id);

    /** Admin. statut null = toutes. */
    Mono<Page<GardeDetaillee>> gardes(StatutGarde statut, Pagination pagination);

    Mono<GardeDetaillee> validerGarde(Utilisateur admin, Long id);

    Mono<GardeDetaillee> rejeterGarde(Utilisateur admin, Long id, String motif);

    /** Officines validées de garde (garde validée) à un moment de ce jour. */
    Mono<List<GardeDetaillee>> deGarde(LocalDate date);

    /** État actuel de chaque officine demandée. */
    Mono<Map<Long, EtatOuverture>> etats(Collection<Long> pharmacieIds);
}
