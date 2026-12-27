package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Profils ProxyMédoc rattachés aux comptes Kernel. Le Kernel authentifie ; ProxyMédoc attribue le
 * rôle (patient, pharmacien, admin) et rattache le pharmacien à sa pharmacie.
 */
public interface ProfilsUseCase {

    /** Identité lue dans un jeton Kernel vérifié. */
    record Identite(String subject, String email) {
    }

    record DemandeInscription(
            String role, String nom, String prenom, String email, String telephone,
            String nomPharmacie, String telephonePharmacie, String licence,
            String adresse, String rue, String quartier, String ville, String pointRepere,
            Double latitude, Double longitude, String horaires, boolean estDeGarde, String contact,
            FichierEnvoye agrementMinsante, FichierEnvoye fichierRc, List<FichierEnvoye> photos) {
    }

    record ProfilCree(Utilisateur utilisateur, Pharmacie pharmacie) {
    }

    /**
     * Profil correspondant à l'identité ; vide si l'utilisateur n'a pas encore de profil. Un email
     * listé dans la configuration admin reçoit automatiquement un profil ADMIN.
     */
    Mono<Utilisateur> resoudre(Identite identite);

    /**
     * Vérifie la demande (rôle, nom, email, position) sans rien créer : appelé avant de créer le
     * compte dans le Kernel, pour ne pas laisser de compte sans profil. {@code email} est l'adresse
     * effective : celle du jeton vérifié quand l'utilisateur est déjà authentifié.
     */
    Mono<Void> verifier(DemandeInscription demande, String email);

    /** Vérifie la demande avec l'email qu'elle contient (création de compte). */
    default Mono<Void> verifier(DemandeInscription demande) {
        return verifier(demande, demande.email());
    }

    /**
     * Crée le profil (et la pharmacie, en attente de validation) du compte Kernel {@code identite}.
     * {@code bearer} sert à créer l'organisation correspondante dans le Kernel.
     */
    Mono<ProfilCree> inscrire(DemandeInscription demande, Identite identite, String bearer);

    /** IDN-03 : profil minimal du patient (null = inchangé, texte vide = effacé). */
    record MajProfil(String nom, String prenom, String telephone, String dateNaissance) {
    }

    /** IDN-03 : met à jour le profil du patient connecté (aucune donnée médicale). */
    Mono<Utilisateur> majProfilPatient(Utilisateur patient, MajProfil maj);

    /**
     * PHA-01 : un patient connecté demande l'ouverture d'une officine (fiche, position au Cameroun,
     * agrément et registre de commerce obligatoires, 3 photos au plus). L'officine est EN_ATTENTE ;
     * le demandeur en devient titulaire quand l'administrateur la valide. Une seule demande en attente.
     * {@code bearer} sert à créer l'organisation correspondante dans le Kernel.
     */
    Mono<Pharmacie> demanderOfficine(Utilisateur demandeur, DemandeInscription demande, String bearer);

    /** PHA-01 : demandes d'ouverture du compte, les plus récentes d'abord. */
    Mono<List<Pharmacie>> mesDemandesOfficine(Utilisateur demandeur);

    /**
     * Rattrapage : crée l'organisation Yowyob des officines de ce compte (dont il est titulaire, ou
     * qu'il a demandé à ouvrir, hors demandes rejetées) qui n'en ont pas encore, parce que la création
     * a échoué ou n'a pas pu être faite à l'inscription. Ne lève jamais d'erreur : un échec est
     * journalisé et sera retenté à la connexion suivante. Renvoie le nombre d'organisations créées.
     */
    Mono<Long> rattraperOrganisations(Utilisateur utilisateur, String bearer);
}
