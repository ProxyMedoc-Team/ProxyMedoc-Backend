package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.domain.model.Pagination;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import com.yowyob.proxymedoc.domain.model.EtatPrescription;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.OrigineOrdonnance;
import com.yowyob.proxymedoc.domain.model.Partage;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Bloc 3 — ordonnances numériques (ORD-01 à ORD-06), leur partage avec une officine (PAR-01 à
 * PAR-03) et la transcription des ordonnances papier (PAP-03). Une ordonnance qui n'est pas visible par l'appelant est signalée « introuvable » (404),
 * pour ne pas révéler son existence. {@code version} : version lue par le client ; si l'ordonnance
 * a changé entre-temps, la commande est refusée (409, CONFLIT_VERSION). {@code null} = pas de contrôle.
 */
public interface PrescriptionsUseCase {

    /** Une ligne telle que saisie par le médecin. */
    record LigneDemandee(Long referentielId, String posologie, String duree, Integer quantite, String unite) {
    }

    /** Ordonnance avec ses lignes, son état calculé et les noms attendus par l'affichage. */
    record PrescriptionDetaillee(Prescription prescription, List<LignePrescription> lignes, EtatPrescription etat,
                                 String medecinNom, String patientNom, Partage partageActif, String pharmacieNom) {
    }

    /** ORD-01 : brouillon pour un patient désigné par son identifiant ou son email. */
    Mono<PrescriptionDetaillee> creer(Utilisateur medecin, Long patientId, String patientEmail);

    /** ORD-01 : remplace toutes les lignes du brouillon. */
    Mono<PrescriptionDetaillee> remplacerLignes(UUID id, Utilisateur medecin, Long version, List<LigneDemandee> lignes);

    /** ORD-01 : supprime un brouillon. */
    Mono<Void> supprimer(UUID id, Utilisateur medecin);

    /** ORD-02 : vérifie l'habilitation, verrouille, attribue code et empreinte. */
    Mono<PrescriptionDetaillee> emettre(UUID id, Utilisateur medecin, Long version, LocalDate dateExpiration);

    /**
     * ORD-03 : selon l'acteur, les plus récentes d'abord ; {@code etat} et {@code origine} filtrent
     * s'ils ne sont pas nuls.
     */
    Mono<Page<PrescriptionDetaillee>> lister(Utilisateur user, EtatPrescription etat, OrigineOrdonnance origine,
                                             Pagination pagination);

    /** ORD-03 : avec le reliquat par ligne. */
    Mono<PrescriptionDetaillee> obtenir(UUID id, Utilisateur user);

    /** ORD-04 : annule le reliquat ; publie {@code PrescriptionCloturee}. */
    Mono<PrescriptionDetaillee> annuler(UUID id, Utilisateur medecin, Long version, String motif);

    /**
     * ORD-05 : corrige une ordonnance émise, avant toute délivrance. Elle passe à REMPLACEE (son
     * partage prend fin, {@code PrescriptionCloturee} est publié) ; renvoie le nouveau brouillon lié,
     * qui reprend ses lignes.
     */
    Mono<PrescriptionDetaillee> remplacer(UUID id, Utilisateur medecin, Long version);

    /**
     * PAP-03 : l'officine destinataire transcrit une ordonnance papier vérifiée conforme. Renvoie la
     * prescription numérisée, émise et déjà transmise à cette officine.
     */
    Mono<PrescriptionDetaillee> transcrire(Long ordonnancePapierId, Utilisateur titulaire, List<LigneDemandee> lignes);

    /** PAR-01 : transmet l'ordonnance à une officine validée (un seul partage actif). */
    Mono<PrescriptionDetaillee> partager(UUID id, Utilisateur patient, Long pharmacieId);

    /** PAR-02 : révoque le partage actif ; refusé si l'officine a des quantités engagées. */
    Mono<PrescriptionDetaillee> revoquerPartage(UUID id, Utilisateur patient);

    /** PAR-02 : révoque et ouvre un nouveau partage, en une seule opération. */
    Mono<PrescriptionDetaillee> transfererPartage(UUID id, Utilisateur patient, Long pharmacieId);

    /** ORD-06 et PAR-03 : expire les ordonnances échues ; renvoie leur nombre. */
    Mono<Long> expirerEchues();
}
