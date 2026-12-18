package com.yowyob.proxymedoc.application.port.in;

import java.util.UUID;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.ResultatVerification;
import com.yowyob.proxymedoc.domain.model.StatutOrdonnance;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface OrdonnancesUseCase {

    /** {@code prescriptionId} : transcription de l'ordonnance (PAP-03), ou {@code null}. */
    record OrdonnanceDetaillee(Ordonnance ordonnance, String patientNom, String pharmacieNom, UUID prescriptionId) {
    }

    /**
     * PAP-01. Patient : PDF, JPG ou PNG (5 Mo au plus) vers une pharmacie validée. Les métadonnées
     * des photos sont retirées ; une empreinte signale un fichier déjà déposé.
     */
    Mono<OrdonnanceDetaillee> envoyer(Utilisateur patient, Long pharmacieId, FichierEnvoye fichier);

    Flux<OrdonnanceDetaillee> lister(Utilisateur user);

    Mono<OrdonnanceDetaillee> obtenir(Long id, Utilisateur user);

    /** Uniquement le patient et la pharmacie destinataire. */
    Mono<FichierStocke> fichier(Long id, Utilisateur user);

    Mono<OrdonnanceDetaillee> changerStatut(Long id, Utilisateur user, StatutOrdonnance statut, String commentaire);

    /**
     * PAP-02 : vérification par la pharmacie destinataire (motif requis si non conforme). Refusée
     * une fois l'ordonnance transcrite (PAP-03) : la transcription repose sur ce résultat.
     */
    Mono<OrdonnanceDetaillee> verifier(Long id, Utilisateur user, ResultatVerification resultat, String motif);
}
