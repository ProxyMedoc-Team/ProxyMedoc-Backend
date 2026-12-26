package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.service.CalculOuverture;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.out.OrganisationKernelPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.Geo;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class ProfilService implements ProfilsUseCase {

    private static final Logger LOGGER = LoggerFactory.getLogger(ProfilService.class);
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MAX_PHOTOS = 3;

    private final UtilisateurRepositoryPort utilisateurs;
    private final PharmacieRepositoryPort pharmacies;
    private final StockageFichiersPort fichiers;
    private final OrganisationKernelPort organisations;
    private final Notificateur notificateur;
    private final Set<String> emailsAdmin;
    private final ResolutionContexte contextes;

    public ProfilService(UtilisateurRepositoryPort utilisateurs, PharmacieRepositoryPort pharmacies,
                         StockageFichiersPort fichiers, OrganisationKernelPort organisations,
                         Notificateur notificateur, @Value("${app.admin.emails:}") List<String> emailsAdmin,
                         ResolutionContexte contextes) {
        this.contextes = contextes;
        this.utilisateurs = utilisateurs;
        this.pharmacies = pharmacies;
        this.fichiers = fichiers;
        this.organisations = organisations;
        this.notificateur = notificateur;
        this.emailsAdmin = emailsAdmin.stream()
                .map(e -> e.trim().toLowerCase(Locale.ROOT))
                .filter(e -> !e.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Mono<Utilisateur> resoudre(Identite identite) {
        return utilisateurs.findByKernelSubject(identite.subject())
                .switchIfEmpty(Mono.defer(() -> estAdminConfigure(identite.email())
                        ? creerAdmin(identite)
                        : Mono.empty()))
                // IDN-08 : rôle et officine du contexte choisi, relus à chaque requête.
                .flatMap(contextes::appliquer);
    }

    private boolean estAdminConfigure(String email) {
        return email != null && emailsAdmin.contains(email.trim().toLowerCase(Locale.ROOT));
    }

    private Mono<Utilisateur> creerAdmin(Identite identite) {
        Utilisateur admin = new Utilisateur();
        admin.setKernelSubject(identite.subject());
        admin.setEmail(identite.email().trim().toLowerCase(Locale.ROOT));
        admin.setRole(Role.ADMIN);
        admin.setNom("Administrateur");
        admin.setDateInscription(LocalDate.now());
        LOGGER.info("Profil administrateur créé pour {}", admin.getEmail());
        return utilisateurs.save(admin);
    }

    @Override
    @Transactional
    public Mono<ProfilCree> inscrire(DemandeInscription d, Identite identite, String bearer) {
        // L'email du profil est celui du compte authentifié (jeton vérifié), jamais celui saisi dans
        // le formulaire : sinon on pourrait s'attribuer l'adresse d'un autre, voire une adresse de
        // ADMIN_EMAILS et donc le rôle ADMIN.
        String emailCompte = normaliser(identite.email());
        String emailSaisi = normaliser(d.email());
        if (!emailCompte.isEmpty() && !emailSaisi.isEmpty() && !emailSaisi.equals(emailCompte)) {
            return Mono.error(new IllegalArgumentException("L'adresse email doit être celle du compte connecté"));
        }
        String email = emailCompte.isEmpty() ? emailSaisi : emailCompte;
        // Promotion ADMIN uniquement sur l'email porté par le jeton, jamais sur une saisie.
        boolean adminConfigure = !emailCompte.isEmpty() && estAdminConfigure(emailCompte);
        String role = role(d);
        Mono<Boolean> dejaInscrit = utilisateurs.findByKernelSubject(identite.subject()).hasElement();
        Mono<Boolean> emailPris = utilisateurs.findByEmail(email).hasElement();
        return verifierNormalise(d, email).then(Mono.zip(dejaInscrit, emailPris)).flatMap(t -> {
            if (t.getT1()) {
                return Mono.error(new IllegalArgumentException("Ce compte a déjà un profil ProxyMédoc"));
            }
            if (t.getT2()) {
                return Mono.error(new IllegalArgumentException("Email déjà utilisé"));
            }
            if (!role.equals("patient") && estAdminConfigure(email)) {
                return Mono.error(new IllegalArgumentException("Cette adresse est réservée à l'administration"));
            }
            Utilisateur u = new Utilisateur();
            u.setKernelSubject(identite.subject());
            u.setEmail(email);
            u.setNom(vide(d.nom()));
            u.setPrenom(vide(d.prenom()));
            u.setTelephone(vide(d.telephone()));
            u.setDateInscription(LocalDate.now());
            if (role.equals("patient")) {
                // Une adresse de ADMIN_EMAILS qui s'inscrit (mode développement) devient administrateur.
                u.setRole(adminConfigure ? Role.ADMIN : Role.PATIENT);
                return utilisateurs.save(u).map(saved -> new ProfilCree(saved, null));
            }
            if (role.equals("medecin")) {
                // Le rôle seul ne permet pas de prescrire : l'émission vérifie l'habilitation
                // (HabilitationPort), validée par l'administrateur.
                u.setRole(Role.MEDECIN);
                return utilisateurs.save(u).map(saved -> new ProfilCree(saved, null));
            }
            u.setRole(Role.PHARMACIE);
            return creerPharmacie(d, u)
                    .flatMap(pharmacie -> {
                        u.setPharmacieId(pharmacie.getId());
                        return utilisateurs.save(u).map(saved -> new ProfilCree(saved, pharmacie));
                    })
                    .flatMap(cree -> notificateur.notifierAdmins(TypeNotification.COMPTE,
                                    "Nouvelle pharmacie à valider : « " + cree.pharmacie().getNom() + " »"
                                            + (cree.pharmacie().getVille() != null ? " (" + cree.pharmacie().getVille() + ")" : "")
                                            + ", inscrite par " + cree.utilisateur().nomAffiche() + ".")
                            .then(rattacherOrganisation(cree, bearer)));
        });
    }

    @Override
    @Transactional
    public Mono<Pharmacie> demanderOfficine(Utilisateur demandeur, DemandeInscription d, String bearer) {
        if (demandeur == null || !demandeur.estPatient()) {
            return Mono.error(new AccesRefuseException("Seul un compte patient peut demander l'ouverture d'une officine"));
        }
        if (texte(d.nomPharmacie()).isEmpty()) {
            return Mono.error(new IllegalArgumentException("Le nom de l'officine est requis"));
        }
        if (d.latitude() == null || d.longitude() == null) {
            return Mono.error(new IllegalArgumentException("Placez l'officine sur la carte (latitude et longitude requises)"));
        }
        if (!Geo.estAuCameroun(d.latitude(), d.longitude())) {
            return Mono.error(new IllegalArgumentException("La pharmacie doit être située au Cameroun : placez-la sur la carte"));
        }
        if (d.agrementMinsante() == null || d.agrementMinsante().estVide()
                || d.fichierRc() == null || d.fichierRc().estVide()) {
            return Mono.error(new IllegalArgumentException(
                    "L'agrément du ministère de la Santé et le registre de commerce (RCCM) sont requis"));
        }
        return pharmacies.parDemandeur(demandeur.getId())
                .any(p -> p.getStatut() == StatutPharmacie.EN_ATTENTE)
                .flatMap(enAttente -> enAttente
                        ? Mono.<Pharmacie>error(new TransitionInterditeException(
                                "Vous avez déjà une demande d'ouverture en attente de validation"))
                        : creerPharmacie(d, demandeur))
                .flatMap(ph -> {
                    ph.setDemandeurId(demandeur.getId());
                    return pharmacies.save(ph);
                })
                .flatMap(ph -> notificateur.notifierAdmins(TypeNotification.COMPTE,
                                "Nouvelle demande d'ouverture d'officine : « " + ph.getNom() + " »"
                                        + (ph.getVille() != null ? " (" + ph.getVille() + ")" : "")
                                        + ", par " + demandeur.nomAffiche() + ".")
                        .then(rattacherOrganisation(new ProfilCree(demandeur, ph), bearer))
                        .map(ProfilCree::pharmacie));
    }

    @Override
    public Mono<List<Pharmacie>> mesDemandesOfficine(Utilisateur demandeur) {
        return pharmacies.parDemandeur(demandeur.getId()).collectList();
    }

    @Override
    public Mono<Utilisateur> majProfilPatient(Utilisateur patient, MajProfil maj) {
        if (patient == null || !patient.estPatient()) {
            return Mono.error(new AccesRefuseException("Réservé aux patients"));
        }
        return utilisateurs.findById(patient.getId())
                .switchIfEmpty(Mono.error(new IntrouvableException("Profil introuvable")))
                .flatMap(u -> {
                    u.majProfil(maj.nom(), maj.prenom(), maj.telephone(), maj.dateNaissance(),
                            CalculOuverture.maintenant().toLocalDate());
                    return utilisateurs.save(u);
                });
    }

    @Override
    public Mono<Void> verifier(DemandeInscription d, String email) {
        return verifierNormalise(d, normaliser(email));
    }

    private static String normaliser(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private static String role(DemandeInscription d) {
        return d.role() == null || d.role().isBlank() ? "patient" : d.role().trim().toLowerCase(Locale.ROOT);
    }

    private static Mono<Void> verifierNormalise(DemandeInscription d, String email) {
        String role = role(d);
        if (!role.equals("patient") && !role.equals("pharmacie") && !role.equals("medecin")) {
            return Mono.error(new IllegalArgumentException("Rôle invalide (valeurs acceptées : patient, pharmacie, medecin)"));
        }
        if ((texte(d.nom()) + " " + texte(d.prenom())).isBlank()) {
            return Mono.error(new IllegalArgumentException("Le nom est requis"));
        }
        if (!EMAIL.matcher(email).matches()) {
            return Mono.error(new IllegalArgumentException("Adresse email invalide"));
        }
        if (role.equals("pharmacie") && d.latitude() != null && d.longitude() != null
                && !Geo.estAuCameroun(d.latitude(), d.longitude())) {
            return Mono.error(new IllegalArgumentException("La pharmacie doit être située au Cameroun : placez-la sur la carte"));
        }
        return Mono.empty();
    }

    private Mono<Pharmacie> creerPharmacie(DemandeInscription d, Utilisateur pharmacien) {
        Pharmacie ph = new Pharmacie();
        String nomPharmacie = texte(d.nomPharmacie());
        ph.setNom(nomPharmacie.isEmpty() ? pharmacien.nomAffiche() : nomPharmacie);
        ph.setRue(vide(d.rue()));
        ph.setQuartier(vide(d.quartier()));
        ph.setVille(vide(d.ville()));
        ph.setPointRepere(vide(d.pointRepere()));
        ph.setAdresse(texte(d.adresse()).isEmpty() ? ph.adresseComplete(false) : d.adresse().trim());
        // Une pharmacie n'est visible des patients qu'après validation par l'admin.
        ph.setStatut(StatutPharmacie.EN_ATTENTE);
        ph.setTelephone(texte(d.telephonePharmacie()).isEmpty() ? vide(d.telephone()) : d.telephonePharmacie().trim());
        ph.setNumeroLicence(vide(d.licence()));
        ph.setHoraires(vide(d.horaires()));
        ph.setEstDeGarde(d.estDeGarde());
        ph.setContact(vide(d.contact()));
        ph.setLatitude(d.latitude());
        ph.setLongitude(d.longitude());
        ph.setDateCreation(LocalDateTime.now());

        Mono<Void> agrement = stocker(d.agrementMinsante(), "documents", TypeFichier.DOCUMENT).doOnNext(ph::setAgrementMinsante).then();
        Mono<Void> rc = stocker(d.fichierRc(), "documents", TypeFichier.DOCUMENT).doOnNext(ph::setFichierRc).then();
        List<FichierEnvoye> photos = d.photos() == null ? List.of()
                : d.photos().stream().filter(f -> f != null && !f.estVide()).limit(MAX_PHOTOS).toList();
        List<String> urls = new ArrayList<>();
        Mono<Void> images = Flux.fromIterable(photos)
                .concatMap(f -> stocker(f, "images", TypeFichier.IMAGE))
                .doOnNext(urls::add)
                .then();
        return agrement.then(rc).then(images).then(Mono.defer(() -> {
            if (!urls.isEmpty()) ph.setPhoto1Url(urls.get(0));
            if (urls.size() > 1) ph.setPhoto2Url(urls.get(1));
            if (urls.size() > 2) ph.setPhoto3Url(urls.get(2));
            return pharmacies.save(ph);
        }));
    }

    private Mono<String> stocker(FichierEnvoye fichier, String dossier, TypeFichier type) {
        return fichier == null || fichier.estVide() ? Mono.empty() : fichiers.stocker(fichier, "pharmacies", dossier, type);
    }

    @Override
    public Mono<Long> rattraperOrganisations(Utilisateur u, String bearer) {
        if (u == null || u.getId() == null || bearer == null) {
            return Mono.just(0L);
        }
        Flux<Pharmacie> titulaire = u.estTitulaire() ? pharmacies.findById(u.getPharmacieId()).flux() : Flux.empty();
        return Flux.concat(titulaire, pharmacies.parDemandeur(u.getId()))
                .distinct(Pharmacie::getId)
                .filter(p -> p.getOrganisationId() == null && p.getStatut() != StatutPharmacie.REJETEE)
                .concatMap(p -> organisations.creer(p, bearer)
                        .flatMap(id -> {
                            p.setOrganisationId(id);
                            return pharmacies.save(p);
                        })
                        .doOnNext(p2 -> LOGGER.info("Organisation Kernel rattrapée pour la pharmacie {}", p2.getId()))
                        .onErrorResume(e -> {
                            LOGGER.warn("Rattrapage de l'organisation Kernel de la pharmacie {} en échec : {}", p.getId(), e.getMessage());
                            return Mono.empty();
                        }))
                .count()
                .onErrorResume(e -> {
                    LOGGER.warn("Rattrapage des organisations Kernel impossible : {}", e.getMessage());
                    return Mono.just(0L);
                });
    }

    /**
     * Crée l'organisation Kernel de la pharmacie. Un échec ne bloque pas l'inscription : la pharmacie
     * fonctionne sans, et {@link #rattraperOrganisations} la recrée à une connexion suivante du compte.
     */
    private Mono<ProfilCree> rattacherOrganisation(ProfilCree cree, String bearer) {
        if (bearer == null) {
            return Mono.just(cree);
        }
        return organisations.creer(cree.pharmacie(), bearer)
                .flatMap(id -> {
                    cree.pharmacie().setOrganisationId(id);
                    return pharmacies.save(cree.pharmacie());
                })
                .map(p -> new ProfilCree(cree.utilisateur(), p))
                .onErrorResume(e -> {
                    LOGGER.warn("Organisation Kernel non créée pour la pharmacie {} : {}", cree.pharmacie().getId(), e.getMessage());
                    return Mono.empty();
                })
                .defaultIfEmpty(cree);
    }

    private static String texte(String v) {
        return v == null ? "" : v.trim();
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
