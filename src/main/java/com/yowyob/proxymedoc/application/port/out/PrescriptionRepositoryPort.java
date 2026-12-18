package com.yowyob.proxymedoc.application.port.out;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Prescription;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Prescriptions et leurs lignes (tables propres au bloc Ordonnances). */
public interface PrescriptionRepositoryPort {

    Mono<Prescription> findById(UUID id);
    Flux<Prescription> findAllById(Iterable<UUID> ids);
    /** Les plus récentes d'abord, brouillons compris. */
    Flux<Prescription> findByMedecinId(Long medecinId);
    /** Les plus récentes d'abord, brouillons compris (le service les filtre). */
    Flux<Prescription> findByPatientId(Long patientId);
    /** Prescriptions émises dont la date d'expiration est strictement antérieure à {@code date}. */
    Flux<Prescription> findEmisesExpireesAvant(LocalDate date);
    /** PAP-03 : transcription d'une ordonnance papier, si elle existe. */
    Mono<Prescription> findByOrdonnancePapierId(Long ordonnancePapierId);
    Flux<Prescription> findByOrdonnancePapierIds(Iterable<Long> ordonnancePapierIds);
    Mono<Prescription> save(Prescription prescription);
    Mono<Void> delete(Prescription prescription);

    /** Numéro unique et croissant, pour les codes d'affichage ORD-AAAA-NNNNNN et NUM-AAAA-NNNNNN. */
    Mono<Long> prochainNumero();

    /** Lignes dans l'ordre de l'ordonnance. */
    Flux<LignePrescription> findLignes(UUID prescriptionId);
    Flux<LignePrescription> findLignes(Iterable<UUID> prescriptionIds);
    /** Remplace toutes les lignes d'un brouillon. */
    Flux<LignePrescription> remplacerLignes(UUID prescriptionId, List<LignePrescription> lignes);
    Mono<Void> supprimerLignes(UUID prescriptionId);
}
