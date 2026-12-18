package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.out.PrescriptionRepositoryPort;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Prescription;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Repository
class PrescriptionRepositoryAdapter implements PrescriptionRepositoryPort {

    private final PrescriptionR2dbcRepository prescriptions;
    private final LignePrescriptionR2dbcRepository lignes;
    private final DatabaseClient db;

    PrescriptionRepositoryAdapter(PrescriptionR2dbcRepository prescriptions, LignePrescriptionR2dbcRepository lignes,
                                  DatabaseClient db) {
        this.prescriptions = prescriptions;
        this.lignes = lignes;
        this.db = db;
    }

    @Override
    public Mono<Prescription> findById(UUID id) {
        return prescriptions.findById(id).cast(Prescription.class);
    }

    @Override
    public Flux<Prescription> findAllById(Iterable<UUID> ids) {
        return prescriptions.findAllById(ids).cast(Prescription.class);
    }

    @Override
    public Flux<Prescription> findByMedecinId(Long medecinId) {
        return prescriptions.findByMedecinIdOrderByDateCreationDesc(medecinId).cast(Prescription.class);
    }

    @Override
    public Flux<Prescription> findByPatientId(Long patientId) {
        return prescriptions.findByPatientIdOrderByDateCreationDesc(patientId).cast(Prescription.class);
    }

    @Override
    public Flux<Prescription> findEmisesExpireesAvant(LocalDate date) {
        return prescriptions.findEmisesExpireesAvant(date).cast(Prescription.class);
    }

    @Override
    public Mono<Prescription> findByOrdonnancePapierId(Long ordonnancePapierId) {
        return prescriptions.findByOrdonnancePapierId(ordonnancePapierId).cast(Prescription.class);
    }

    @Override
    public Flux<Prescription> findByOrdonnancePapierIds(Iterable<Long> ordonnancePapierIds) {
        List<Long> ids = new ArrayList<>();
        ordonnancePapierIds.forEach(ids::add);
        return ids.isEmpty() ? Flux.empty() : prescriptions.findByOrdonnancePapierIdIn(ids).cast(Prescription.class);
    }

    @Override
    public Mono<Prescription> save(Prescription prescription) {
        return prescriptions.save(Entites.versEntite(prescription, PrescriptionEntity.class, PrescriptionEntity::new))
                .cast(Prescription.class);
    }

    @Override
    public Mono<Void> delete(Prescription prescription) {
        return prescriptions.deleteById(prescription.getId());
    }

    @Override
    public Mono<Long> prochainNumero() {
        return db.sql("SELECT nextval('prescription_code_seq') AS numero")
                .map(row -> row.get("numero", Long.class))
                .one();
    }

    @Override
    public Flux<LignePrescription> findLignes(UUID prescriptionId) {
        return lignes.findByPrescriptionIdOrderByOrdre(prescriptionId).cast(LignePrescription.class);
    }

    @Override
    public Flux<LignePrescription> findLignes(Iterable<UUID> prescriptionIds) {
        List<UUID> ids = new ArrayList<>();
        prescriptionIds.forEach(ids::add);
        return ids.isEmpty() ? Flux.empty() : lignes.findByPrescriptionIds(ids).cast(LignePrescription.class);
    }

    @Override
    public Flux<LignePrescription> remplacerLignes(UUID prescriptionId, List<LignePrescription> nouvelles) {
        List<LignePrescriptionEntity> entites = nouvelles.stream()
                .map(l -> Entites.versEntite(l, LignePrescriptionEntity.class, LignePrescriptionEntity::new))
                .peek(l -> l.setId(null))
                .toList();
        return lignes.deleteByPrescriptionId(prescriptionId)
                .thenMany(lignes.saveAll(entites))
                .cast(LignePrescription.class);
    }

    @Override
    public Mono<Void> supprimerLignes(UUID prescriptionId) {
        return lignes.deleteByPrescriptionId(prescriptionId).then();
    }
}
