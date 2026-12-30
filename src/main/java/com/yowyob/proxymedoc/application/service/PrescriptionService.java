package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.domain.model.Pagination;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.reactive.TransactionalOperator;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsEngagementUseCase;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase;
import com.yowyob.proxymedoc.application.port.out.EngagementRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import com.yowyob.proxymedoc.application.port.out.HabilitationPort;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PartageRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PrescriptionRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReferentielPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.ConflitVersionException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.EtatPrescription;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.OrigineOrdonnance;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.Partage;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.PrescriptionCloturee;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnanceDelivree;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnanceEmise;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.OrdonnancePartagee;
import com.yowyob.proxymedoc.domain.model.evenement.Evenements.PartageRevoque;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Bloc 3 — ordonnances numériques, partages et transcription des ordonnances papier. Dépend seulement des blocs placés avant lui
 * (comptes et habilitations, référentiel, officines) ; il prévient le bloc Réservation par
 * l'événement {@link PrescriptionCloturee} et lui offre {@link PrescriptionsEngagementUseCase}.
 *
 * <p>Notifications neutres (NOT-01) : seul le code d'affichage de l'ordonnance y figure, jamais un
 * nom de médicament.
 */
@Service
public class PrescriptionService implements PrescriptionsUseCase, PrescriptionsEngagementUseCase {

    private static final Logger LOGGER = LoggerFactory.getLogger(PrescriptionService.class);
    static final int LIGNES_MAX = 20;

    private final PrescriptionRepositoryPort prescriptions;
    private final OrdonnanceRepositoryPort ordonnancesPapier;
    private final PartageRepositoryPort partages;
    private final EngagementRepositoryPort engagements;
    private final UtilisateurRepositoryPort utilisateurs;
    private final PharmacieRepositoryPort pharmacies;
    private final ReferentielPort referentiel;
    private final HabilitationPort habilitations;
    private final EvenementsPort evenements;
    private final TransactionalOperator transaction;
    private final AuditMetier audit;

    public PrescriptionService(PrescriptionRepositoryPort prescriptions, OrdonnanceRepositoryPort ordonnancesPapier,
                               PartageRepositoryPort partages,
                               EngagementRepositoryPort engagements, UtilisateurRepositoryPort utilisateurs,
                               PharmacieRepositoryPort pharmacies, ReferentielPort referentiel,
                               HabilitationPort habilitations, EvenementsPort evenements,
                               TransactionalOperator transaction, AuditMetier audit) {
        this.prescriptions = prescriptions;
        this.ordonnancesPapier = ordonnancesPapier;
        this.partages = partages;
        this.engagements = engagements;
        this.utilisateurs = utilisateurs;
        this.pharmacies = pharmacies;
        this.referentiel = referentiel;
        this.habilitations = habilitations;
        this.evenements = evenements;
        this.transaction = transaction;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ ORD-01 : brouillon

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> creer(Utilisateur medecin, Long patientId, String patientEmail) {
        if (medecin == null || !medecin.estMedecin()) {
            return Mono.error(new AccesRefuseException("Seul un médecin peut rédiger une ordonnance"));
        }
        Mono<Utilisateur> patient;
        if (patientId != null) {
            patient = utilisateurs.findById(patientId);
        } else if (patientEmail != null && !patientEmail.isBlank()) {
            patient = utilisateurs.findByEmail(patientEmail.trim().toLowerCase(Locale.ROOT));
        } else {
            return Mono.error(new IllegalArgumentException("Le patient est requis (patientId ou patientEmail)"));
        }
        return patient.filter(Utilisateur::estPatient)
                .switchIfEmpty(Mono.error(new IllegalArgumentException("Patient introuvable")))
                .flatMap(p -> prescriptions.save(Prescription.creer(medecin, p, LocalDateTime.now())))
                .flatMap(saved -> audit.enregistrer(medecin, "PRESCRIPTION", saved.getId(),
                                "PRESCRIPTION_BROUILLON_CREE", null, saved.getStatut().name())
                        .thenReturn(saved))
                .flatMap(this::detailler);
    }

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> remplacerLignes(UUID id, Utilisateur medecin, Long version,
                                                       List<LigneDemandee> demandees) {
        if (demandees == null || demandees.isEmpty()) {
            return Mono.error(new IllegalArgumentException("L'ordonnance doit contenir au moins une ligne"));
        }
        if (demandees.size() > LIGNES_MAX) {
            return Mono.error(new IllegalArgumentException("Une ordonnance contient au plus " + LIGNES_MAX + " lignes"));
        }
        return trouverDuMedecin(id, medecin)
                .flatMap(p -> {
                    verifierVersion(p, version);
                    p.verifierModifiable(medecin);
                    return Flux.range(0, demandees.size())
                            .concatMap(i -> construireLigne(id, i + 1, demandees.get(i)))
                            .collectList()
                            .flatMap(lignes -> prescriptions.remplacerLignes(id, lignes).then())
                            // Sauvegarder l'en-tête incrémente sa version : un autre client qui a lu
                            // l'ancien contenu verra un conflit au lieu d'écraser ces lignes.
                            .then(prescriptions.save(p))
                            .flatMap(saved -> audit.enregistrer(medecin, "PRESCRIPTION", saved.getId(),
                                            "PRESCRIPTION_LIGNES_MODIFIEES", saved.getStatut().name(),
                                            saved.getStatut().name())
                                    .thenReturn(saved));
                })
                .flatMap(this::detailler);
    }

    private Mono<LignePrescription> construireLigne(UUID prescriptionId, int ordre, LigneDemandee d) {
        if (d == null) {
            return Mono.error(new IllegalArgumentException("Ligne " + ordre + " vide"));
        }
        return referentiel.trouver(d.referentielId())
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .map(produit -> LignePrescription.creer(prescriptionId, ordre, produit.orElse(null), d.posologie(),
                        d.duree(), d.quantite(), d.unite()));
    }

    @Override
    @Transactional
    public Mono<Void> supprimer(UUID id, Utilisateur medecin) {
        return trouverDuMedecin(id, medecin)
                .flatMap(p -> {
                    p.verifierModifiable(medecin);
                    return prescriptions.supprimerLignes(id).then(prescriptions.delete(p))
                            .then(audit.enregistrer(medecin, "PRESCRIPTION", id,
                                    "PRESCRIPTION_BROUILLON_SUPPRIME", p.getStatut().name(), "SUPPRIMEE"));
                });
    }

    // ------------------------------------------------------------------ ORD-02 : émission

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> emettre(UUID id, Utilisateur medecin, Long version, LocalDate dateExpiration) {
        return trouverDuMedecin(id, medecin)
                .flatMap(p -> {
                    verifierVersion(p, version);
                    return Mono.zip(prescriptions.findLignes(id).collectList(), habilitations.estMedecinHabilite(medecin))
                            .flatMap(t -> {
                                LocalDateTime maintenant = LocalDateTime.now();
                                // Tout est vérifié avant de consommer un numéro de code.
                                p.verifierEmission(medecin, t.getT2(), t.getT1(), dateExpiration, maintenant.toLocalDate());
                                return prescriptions.prochainNumero().map(numero -> {
                                    p.emettre(medecin, t.getT2(), t.getT1(), numero, dateExpiration, maintenant);
                                    return p;
                                });
                            });
                })
                .flatMap(prescriptions::save)
                .flatMap(saved -> audit.enregistrer(medecin, "PRESCRIPTION", saved.getId(),
                                "PRESCRIPTION_EMISE", "BROUILLON", saved.getStatut().name())
                        .then(evenements.publier(new OrdonnanceEmise(saved.getCode(), saved.getPatientId(), false)))
                        .thenReturn(saved))
                .flatMap(this::detailler);
    }

    // ------------------------------------------------------------------ ORD-03 : consultation

    @Override
    public Mono<Page<PrescriptionDetaillee>> lister(Utilisateur user, EtatPrescription etat, OrigineOrdonnance origine,
                                                    Pagination pagination) {
        // TEC-02 : les plus récentes d'abord, sauf ?tri=date (les plus anciennes d'abord).
        Comparator<java.time.LocalDateTime> sens = pagination.inverse(true)
                ? Comparator.naturalOrder() : Comparator.reverseOrder();
        LocalDate aujourdHui = LocalDate.now();
        Flux<Prescription> liste;
        if (user == null) {
            liste = Flux.empty();
        } else if (user.estMedecin()) {
            liste = prescriptions.findByMedecinId(user.getId());
        } else if (user.estPatient()) {
            liste = prescriptions.findByPatientId(user.getId()).filter(p -> !p.estBrouillon());
        } else if (user.estTitulaire()) {
            liste = partages.findActifsParPharmacie(user.getPharmacieId())
                    .map(Partage::getPrescriptionId)
                    .collectList()
                    .flatMapMany(ids -> ids.isEmpty() ? Flux.empty() : prescriptions.findAllById(ids))
                    .filter(p -> p.estActive(aujourdHui));
        } else {
            // L'administrateur n'a jamais accès au contenu des ordonnances.
            liste = Flux.empty();
        }
        return liste.filter(p -> origine == null || p.getOrigine() == origine)
                .collectList()
                .flatMap(this::detaillerTous)
                .map(details -> details.stream()
                        .filter(d -> etat == null || d.etat() == etat)
                        .sorted(Comparator.comparing((PrescriptionDetaillee d) -> d.prescription().getDateCreation(),
                                Comparator.nullsLast(sens)))
                        .toList())
                .map(details -> Page.de(details, pagination.page(), pagination.taille()));
    }

    @Override
    public Mono<PrescriptionDetaillee> obtenir(UUID id, Utilisateur user) {
        return trouverVisible(id, user).flatMap(this::detailler);
    }

    // ------------------------------------------------------------------ ORD-04 : annulation

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> annuler(UUID id, Utilisateur medecin, Long version, String motif) {
        return trouverDuMedecin(id, medecin)
                .flatMap(p -> {
                    verifierVersion(p, version);
                    return prescriptions.findLignes(id).collectList().map(lignes -> {
                        p.annuler(medecin, motif, lignes);
                        return p;
                    });
                })
                .flatMap(prescriptions::save)
                .flatMap(saved -> audit.enregistrer(medecin, "PRESCRIPTION", saved.getId(),
                                "PRESCRIPTION_ANNULEE", "EMISE", saved.getStatut().name())
                        .then(cloturer(saved)).thenReturn(saved))
                .flatMap(this::detailler);
    }

    // ------------------------------------------------------------------ ORD-05 : correction

    /**
     * La nouvelle version est enregistrée avant l'ancienne : chacune référence l'autre (clés
     * étrangères). Les lignes sont recopiées sans quantités engagées ni délivrées.
     */
    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> remplacer(UUID id, Utilisateur medecin, Long version) {
        return trouverDuMedecin(id, medecin)
                .flatMap(ancienne -> {
                    verifierVersion(ancienne, version);
                    return prescriptions.findLignes(id).collectList().flatMap(lignes -> {
                        Prescription nouvelle = ancienne.remplacer(medecin, lignes, LocalDateTime.now());
                        String ancienStatut = ancienne.getStatut().name();
                        List<LignePrescription> copies = lignes.stream()
                                .map(l -> l.copierPour(nouvelle.getId()))
                                .toList();
                        return prescriptions.save(nouvelle)
                                .flatMap(saved -> prescriptions.remplacerLignes(saved.getId(), copies).then()
                                        .then(prescriptions.save(ancienne))
                                        .flatMap(remplacee -> audit.enregistrer(medecin, "PRESCRIPTION",
                                                        remplacee.getId(), "PRESCRIPTION_REMPLACEE", ancienStatut,
                                                        remplacee.getStatut().name())
                                                .then(cloturer(remplacee)))
                                        .thenReturn(saved));
                    });
                })
                .flatMap(this::detailler);
    }

    // ------------------------------------------------------------------ PAP-03 : transcription

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> transcrire(Long ordonnancePapierId, Utilisateur titulaire,
                                                  List<LigneDemandee> demandees) {
        if (demandees == null || demandees.isEmpty()) {
            return Mono.error(new IllegalArgumentException("La transcription doit contenir au moins une ligne"));
        }
        if (demandees.size() > LIGNES_MAX) {
            return Mono.error(new IllegalArgumentException("Une ordonnance contient au plus " + LIGNES_MAX + " lignes"));
        }
        return ControleAcces.exigerAcces(ordonnancesPapier.findById(ordonnancePapierId), titulaire,
                        (u, papier) -> papier.estVisiblePar(u), "transcrire une ordonnance", "Ordonnance")
                .flatMap(papier -> {
                    Prescription.verifierTranscriptible(papier, titulaire);
                    return prescriptions.findByOrdonnancePapierId(ordonnancePapierId).hasElement()
                            .flatMap(dejaTranscrite -> {
                                if (dejaTranscrite) {
                                    return Mono.error(new TransitionInterditeException(
                                            "Cette ordonnance papier a déjà été transcrite"));
                                }
                                // Les lignes sont validées avant de consommer un numéro de code.
                                return Flux.range(0, demandees.size())
                                        .concatMap(i -> construireLigne(null, i + 1, demandees.get(i)))
                                        .collectList()
                                        .zipWith(prescriptions.prochainNumero())
                                        .flatMap(t -> enregistrerTranscription(papier, titulaire, t.getT2(), t.getT1()));
                            });
                })
                .flatMap(this::detailler);
    }

    private Mono<Prescription> enregistrerTranscription(Ordonnance papier, Utilisateur titulaire, long numero,
                                                        List<LignePrescription> lignes) {
        Prescription p = Prescription.transcrire(papier, titulaire, numero, LocalDateTime.now());
        lignes.forEach(l -> l.setPrescriptionId(p.getId()));
        return prescriptions.save(p)
                .flatMap(saved -> prescriptions.remplacerLignes(saved.getId(), lignes).then()
                        // La transcription est d'emblée transmise à l'officine qui l'a saisie (PAR-01).
                        .then(partages.save(Partage.ouvrir(saved.getId(), papier.getPharmacieId(), LocalDateTime.now())))
                        .then(audit.enregistrer(titulaire, "ORDONNANCE_PAPIER", papier.getId(), "PRESCRIPTION",
                                saved.getId(), "PRESCRIPTION_TRANSCRITE", null, saved.getStatut().name()))
                        .then(evenements.publier(new OrdonnanceEmise(saved.getCode(), saved.getPatientId(), true)))
                        .thenReturn(saved));
    }

    /**
     * Fin de vie d'une ordonnance émise (annulation ou expiration) : le partage actif prend fin
     * (PAR-03), le bloc Réservation est prévenu par événement, et les intéressés par notification.
     */
    private Mono<Void> cloturer(Prescription p) {
        return terminerPartage(p.getId())
                // Le bloc 5 prévient le patient et l'ancienne officine (MessagesNeutres).
                .flatMap(pharmacieId -> evenements.publier(new PrescriptionCloturee(p.getId(), p.getStatut(),
                        pharmacieId.orElse(null), p.getCode(), p.getPatientId())));
    }

    /** Termine le partage actif s'il existe ; renvoie l'officine concernée. */
    private Mono<Optional<Long>> terminerPartage(UUID prescriptionId) {
        return partages.findActif(prescriptionId)
                .flatMap(partage -> {
                    partage.terminer(LocalDateTime.now());
                    return partages.save(partage).map(saved -> Optional.of(saved.getPharmacieId()));
                })
                .defaultIfEmpty(Optional.empty());
    }

    // ------------------------------------------------------------------ ORD-06 : expiration

    /**
     * Une transaction par ordonnance : un conflit n'annule pas les autres expirations du lot ; il
     * est journalisé et l'ordonnance sera reprise au passage suivant.
     */
    @Override
    public Mono<Long> expirerEchues() {
        LocalDate aujourdHui = LocalDate.now();
        return prescriptions.findEmisesExpireesAvant(aujourdHui)
                .filter(p -> p.expirerSiDepassee(aujourdHui))
                .concatMap(p -> prescriptions.save(p)
                        .flatMap(saved -> audit.enregistrerSysteme(null, null, "PRESCRIPTION", saved.getId(),
                                        "PRESCRIPTION_EXPIREE", "EMISE", saved.getStatut().name())
                                .then(cloturer(saved)).thenReturn(saved))
                        .as(transaction::transactional)
                        .onErrorResume(e -> {
                            LOGGER.warn("Expiration de l'ordonnance {} reportée : {}", p.getId(), e.getMessage());
                            return Mono.empty();
                        }))
                .count();
    }

    // ------------------------------------------------------------------ PAR-01 à PAR-03 : partages

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> partager(UUID id, Utilisateur patient, Long pharmacieId) {
        return trouverDuPatientActive(id, patient)
                .flatMap(p -> partages.findActif(id).hasElement().flatMap(dejaPartagee -> dejaPartagee
                        ? Mono.<Prescription>error(new TransitionInterditeException(
                                "Cette ordonnance est déjà transmise à une officine : utilisez le transfert"))
                        : ouvrirPartage(p, pharmacieId)))
                .flatMap(p -> audit.enregistrer(patient, "OFFICINE", pharmacieId, "PRESCRIPTION", p.getId(),
                                "PRESCRIPTION_PARTAGEE", "NON_PARTAGEE", "PARTAGEE")
                        .thenReturn(p))
                .flatMap(this::detailler);
    }

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> revoquerPartage(UUID id, Utilisateur patient) {
        return trouverDuPatient(id, patient)
                .flatMap(p -> fermerPartageActif(p).thenReturn(p))
                .flatMap(p -> audit.enregistrer(patient, "PRESCRIPTION", p.getId(),
                                "PRESCRIPTION_PARTAGE_REVOQUE", "PARTAGEE", "NON_PARTAGEE")
                        .thenReturn(p))
                .flatMap(this::detailler);
    }

    @Override
    @Transactional
    public Mono<PrescriptionDetaillee> transfererPartage(UUID id, Utilisateur patient, Long pharmacieId) {
        return trouverDuPatientActive(id, patient)
                .flatMap(p -> partages.findActif(id)
                        .switchIfEmpty(Mono.error(new TransitionInterditeException(
                                "Cette ordonnance n'est transmise à aucune officine : transmettez-la d'abord")))
                        .flatMap(actif -> Objects.equals(actif.getPharmacieId(), pharmacieId)
                                ? Mono.<Prescription>error(new IllegalArgumentException(
                                        "L'ordonnance est déjà transmise à cette officine"))
                                // Révocation puis nouveau partage, dans la même transaction.
                                : fermerPartageActif(p).then(ouvrirPartage(p, pharmacieId))))
                .flatMap(p -> audit.enregistrer(patient, "OFFICINE", pharmacieId, "PRESCRIPTION", p.getId(),
                                "PRESCRIPTION_PARTAGE_TRANSFERE", "PARTAGEE", "PARTAGEE")
                        .thenReturn(p))
                .flatMap(this::detailler);
    }

    /** Révoque le partage actif, sauf si l'officine a encore des quantités engagées (réservations ouvertes). */
    private Mono<Void> fermerPartageActif(Prescription p) {
        return partages.findActif(p.getId())
                .switchIfEmpty(Mono.error(new TransitionInterditeException("Aucun partage actif pour cette ordonnance")))
                .flatMap(actif -> engagements.aDesEngagements(p.getId(), actif.getPharmacieId())
                        .flatMap(engage -> {
                            if (engage) {
                                return Mono.error(new TransitionInterditeException("Une réservation en cours chez "
                                        + "cette officine bloque des quantités : annulez-la d'abord"));
                            }
                            actif.revoquer(LocalDateTime.now());
                            return partages.save(actif);
                        })
                        .flatMap(saved -> evenements.publier(new PartageRevoque(p.getCode(), saved.getPharmacieId()))));
    }

    private Mono<Prescription> ouvrirPartage(Prescription p, Long pharmacieId) {
        if (pharmacieId == null) {
            return Mono.error(new IllegalArgumentException("L'officine destinataire est requise"));
        }
        return pharmacies.findById(pharmacieId)
                .filter(Pharmacie::estValidee)
                .switchIfEmpty(Mono.error(new IllegalArgumentException("Pharmacie introuvable")))
                .flatMap(ph -> partages.save(Partage.ouvrir(p.getId(), pharmacieId, LocalDateTime.now())))
                .flatMap(saved -> evenements.publier(new OrdonnancePartagee(p.getCode(), pharmacieId)))
                .thenReturn(p);
    }

    // ------------------------------------------------------------------ ORD-07 : engagements (bloc 4)

    @Override
    @Transactional
    public Mono<Void> engager(UUID prescriptionId, Long ligneId, Long pharmacieId, int quantite) {
        return ligneServie(prescriptionId, ligneId, pharmacieId, quantite)
                .flatMap(l -> engagements.engager(ligneId, pharmacieId, quantite))
                .flatMap(ok -> ok ? Mono.<Void>empty() : Mono.error(new TransitionInterditeException(
                        "La quantité dépasse le reliquat de l'ordonnance")));
    }

    @Override
    @Transactional
    public Mono<Void> desengager(UUID prescriptionId, Long ligneId, Long pharmacieId, int quantite) {
        if (quantite <= 0) {
            return Mono.error(new IllegalArgumentException("La quantité doit être positive"));
        }
        return prescriptions.findById(prescriptionId)
                .switchIfEmpty(Mono.error(new IntrouvableException("Ordonnance introuvable")))
                .flatMap(p -> ligneDe(prescriptionId, ligneId))
                .flatMap(l -> engagements.desengager(ligneId, pharmacieId, quantite))
                .flatMap(ok -> ok ? Mono.<Void>empty() : Mono.error(new TransitionInterditeException(
                        "Cette officine n'a pas autant de quantités engagées sur la ligne")));
    }

    @Override
    @Transactional
    public Mono<Void> delivrer(UUID prescriptionId, Long ligneId, Long pharmacieId, int quantite) {
        return ligneServie(prescriptionId, ligneId, pharmacieId, quantite)
                .flatMap(l -> engagements.delivrer(ligneId, pharmacieId, quantite))
                .flatMap(ok -> ok ? Mono.<Void>empty() : Mono.error(new TransitionInterditeException(
                        "Cette officine n'a pas autant de quantités engagées sur la ligne")))
                .then(prescriptions.findLignes(prescriptionId).all(LignePrescription::estTotalementDelivree))
                .flatMap(tout -> tout ? cloturerDelivrance(prescriptionId) : Mono.empty());
    }

    /** PAR-03 : délivrance totale, l'officine perd l'accès ; le médecin est prévenu, sans détail. */
    private Mono<Void> cloturerDelivrance(UUID prescriptionId) {
        return prescriptions.findById(prescriptionId)
                .flatMap(p -> terminerPartage(prescriptionId)
                        // Une ordonnance numérisée n'a pas de prescripteur à prévenir.
                        .then(p.getMedecinId() == null ? Mono.<Void>empty()
                                : evenements.publier(new OrdonnanceDelivree(p.getCode(), p.getMedecinId()))));
    }

    /** Ligne d'une ordonnance active et partagée avec cette officine. */
    private Mono<LignePrescription> ligneServie(UUID prescriptionId, Long ligneId, Long pharmacieId, int quantite) {
        if (quantite <= 0) {
            return Mono.error(new IllegalArgumentException("La quantité doit être positive"));
        }
        LocalDate aujourdHui = LocalDate.now();
        return prescriptions.findById(prescriptionId)
                .switchIfEmpty(Mono.error(new IntrouvableException("Ordonnance introuvable")))
                .flatMap(p -> p.estActive(aujourdHui)
                        ? partages.findActif(prescriptionId)
                        : Mono.error(new TransitionInterditeException("L'ordonnance n'est plus active")))
                .filter(partage -> Objects.equals(partage.getPharmacieId(), pharmacieId))
                .switchIfEmpty(Mono.error(new TransitionInterditeException(
                        "L'ordonnance n'est pas transmise à cette officine")))
                .flatMap(partage -> ligneDe(prescriptionId, ligneId));
    }

    private Mono<LignePrescription> ligneDe(UUID prescriptionId, Long ligneId) {
        return prescriptions.findLignes(prescriptionId)
                .filter(l -> Objects.equals(l.getId(), ligneId))
                .next()
                .switchIfEmpty(Mono.error(new IntrouvableException("Ligne d'ordonnance introuvable")));
    }

    // ------------------------------------------------------------------ accès et contrôles

    /** Ordonnance visible par l'utilisateur ; sinon 404, pour ne pas révéler qu'elle existe. */
    private Mono<Prescription> trouverVisible(UUID id, Utilisateur user) {
        LocalDate aujourdHui = LocalDate.now();
        return ControleAcces.exigerAccesAsync(prescriptions.findById(id), user,
                (u, p) -> partages.findActif(id)
                        .map(partage -> u != null && u.gere(partage.getPharmacieId()))
                        .defaultIfEmpty(false)
                        .map(partageVersSonOfficine -> p.estVisiblePar(u, partageVersSonOfficine, aujourdHui)),
                "consulter une ordonnance", "Ordonnance");
    }

    private Mono<Prescription> trouverDuMedecin(UUID id, Utilisateur medecin) {
        return prescriptions.findById(id)
                .filter(p -> p.estDuMedecin(medecin))
                .switchIfEmpty(Mono.error(new IntrouvableException("Ordonnance introuvable")));
    }

    private Mono<Prescription> trouverDuPatient(UUID id, Utilisateur patient) {
        return prescriptions.findById(id)
                .filter(p -> p.estDuPatient(patient) && !p.estBrouillon())
                .switchIfEmpty(Mono.error(new IntrouvableException("Ordonnance introuvable")));
    }

    /** Ordonnance du patient, encore servable : émise, non expirée, pas entièrement délivrée. */
    private Mono<Prescription> trouverDuPatientActive(UUID id, Utilisateur patient) {
        LocalDate aujourdHui = LocalDate.now();
        return trouverDuPatient(id, patient)
                .flatMap(p -> prescriptions.findLignes(id).collectList().flatMap(lignes -> {
                    if (!p.estActive(aujourdHui) || p.etat(lignes) == EtatPrescription.TOTALEMENT_DELIVREE) {
                        return Mono.error(new TransitionInterditeException(
                                "Cette ordonnance n'est plus active : elle ne peut plus être transmise"));
                    }
                    return Mono.just(p);
                }));
    }

    private static void verifierVersion(Prescription p, Long attendue) {
        if (attendue != null && !attendue.equals(p.getVersion())) {
            throw new ConflitVersionException("L'ordonnance a été modifiée entre-temps : relisez-la puis réessayez");
        }
    }

    // ------------------------------------------------------------------ détail pour l'affichage

    private Mono<PrescriptionDetaillee> detailler(Prescription p) {
        return detaillerTous(List.of(p)).map(liste -> liste.get(0));
    }

    /** Lignes, partage actif et noms, chargés par lots (pas une requête par ordonnance). */
    private Mono<List<PrescriptionDetaillee>> detaillerTous(List<Prescription> liste) {
        if (liste.isEmpty()) {
            return Mono.just(List.of());
        }
        List<UUID> ids = liste.stream().map(Prescription::getId).toList();
        List<Long> personnes = liste.stream()
                .flatMap(p -> Stream.of(p.getMedecinId(), p.getPatientId()))
                .filter(Objects::nonNull).distinct().toList();
        return Mono.zip(
                        prescriptions.findLignes(ids).collectMultimap(LignePrescription::getPrescriptionId),
                        partages.findActifs(ids).collectMap(Partage::getPrescriptionId),
                        utilisateurs.findAllById(personnes).collectMap(Utilisateur::getId, Utilisateur::nomAffiche))
                .flatMap(t -> {
                    List<Long> officines = t.getT2().values().stream().map(Partage::getPharmacieId).distinct().toList();
                    Mono<Map<Long, String>> noms = officines.isEmpty()
                            ? Mono.just(Map.of())
                            : pharmacies.findAllById(officines).collectMap(Pharmacie::getId, Pharmacie::getNom);
                    return noms.map(nomsOfficines -> {
                        List<PrescriptionDetaillee> details = new ArrayList<>();
                        for (Prescription p : liste) {
                            List<LignePrescription> lignes = trier(t.getT1().get(p.getId()));
                            Partage partage = t.getT2().get(p.getId());
                            String medecin = t.getT3().get(p.getMedecinId());
                            details.add(new PrescriptionDetaillee(p, lignes, p.etat(lignes),
                                    medecin == null ? null : "Dr " + medecin, t.getT3().get(p.getPatientId()), partage,
                                    partage == null ? null : nomsOfficines.get(partage.getPharmacieId())));
                        }
                        return details;
                    });
                });
    }

    private static List<LignePrescription> trier(Collection<LignePrescription> lignes) {
        if (lignes == null) {
            return List.of();
        }
        return lignes.stream()
                .sorted(Comparator.comparing(LignePrescription::getOrdre, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }
}
