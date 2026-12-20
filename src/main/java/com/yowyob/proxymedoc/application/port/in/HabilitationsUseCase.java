package com.yowyob.proxymedoc.application.port.in;

import java.time.LocalDate;
import java.util.List;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Habilitation;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutHabilitation;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Bloc 1 — IDN-04 (demande) et IDN-05 (décision de l'administrateur). */
public interface HabilitationsUseCase {

    /** Habilitation et son titulaire (pour l'administrateur). */
    record HabilitationDetaillee(Habilitation habilitation, Utilisateur titulaire) {
    }

    /**
     * IDN-04 : un médecin ou un pharmacien titulaire envoie son numéro d'inscription à l'Ordre et
     * ses pièces (1 à 3). 409 si une demande est déjà en cours ou validée. Les admins sont notifiés.
     */
    Mono<Habilitation> demander(Utilisateur demandeur, TypeHabilitation type, String numero, List<FichierEnvoye> pieces);

    /** Les habilitations du compte, les plus récentes d'abord. */
    Mono<List<Habilitation>> miennes(Utilisateur utilisateur);

    /** IDN-05 : statut null = toutes ; DEMANDEE (file d'attente) : les plus anciennes d'abord. */
    Mono<Page<HabilitationDetaillee>> parStatut(StatutHabilitation statut, Pagination pagination);

    Mono<HabilitationDetaillee> valider(Utilisateur admin, Long id, LocalDate dateExpiration);

    Mono<HabilitationDetaillee> rejeter(Utilisateur admin, Long id, String motif);

    Mono<HabilitationDetaillee> suspendre(Utilisateur admin, Long id, String motif);

    Mono<HabilitationDetaillee> reactiver(Utilisateur admin, Long id);

    /** Pièce justificative n° {@code numero} (à partir de 1) ; 404 si elle n'existe pas. */
    Mono<FichierStocke> piece(Long id, int numero);
}
