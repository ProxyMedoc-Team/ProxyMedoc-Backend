package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.DecisionAgrement;
import java.util.List;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.InfosPharmacie;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Consultation et gestion des pharmacies. */
public interface PharmaciesUseCase {

    /** Un médicament du catalogue d'une pharmacie, avec son stock et son prix. */
    record LigneCatalogue(Medicament medicament, Stock stock) {
    }

    /**
     * complet = vue de l'officine elle-même (ou de l'admin) : toutes les offres, quantités exactes.
     * Sinon vue publique : seulement les offres actives et publiées, sans le stock physique.
     */
    record PharmacieDetaillee(Pharmacie pharmacie, List<LigneCatalogue> catalogue, boolean complet) {
    }

    /** source = « ors » (tracé routier) ou « fallback » (ligne droite, distance et durée inconnues). */
    record ResultatItineraire(List<List<Double>> geometrie, Double distanceKm, Long dureeMin, String source) {
    }

    /** Admin : toutes ; autres : les pharmacies validées. */
    Flux<Pharmacie> lister(Utilisateur viewer);

    Flux<PharmacieDetaillee> validesDetaillees();

    /** 404 si la pharmacie n'existe pas ou n'est pas visible par cet utilisateur. */
    Mono<Pharmacie> trouverVisible(Long id, Utilisateur viewer);

    /** Vue publique (offres visibles uniquement). */
    Mono<PharmacieDetaillee> detailler(Pharmacie pharmacie);

    /** Vue de l'officine ou de l'admin : toutes les offres, quantités exactes. */
    Mono<PharmacieDetaillee> detaillerComplet(Pharmacie pharmacie);

    /** Pharmacie du pharmacien connecté (404 sinon). */
    Mono<Pharmacie> maPharmacie(Utilisateur pharmacien);

    /** PHA-02 : officines d'un statut (null = toutes), les plus anciennes demandes d'abord. */
    Mono<Page<Pharmacie>> parStatut(StatutPharmacie statut, Pagination pagination);

    /**
     * PHA-02 : valider, rejeter (motif), suspendre (motif) ou rouvrir. 409 si l'officine n'est pas
     * dans le bon statut ou vient d'être traitée par un autre administrateur. Le titulaire est notifié.
     */
    Mono<Pharmacie> deciderAgrement(Utilisateur admin, Long id, DecisionAgrement decision, String motif);

    /**
     * Ancienne route PATCH /status : la décision se déduit du statut demandé (mêmes règles que
     * {@link #deciderAgrement}), motif facultatif.
     */
    Mono<Pharmacie> changerStatut(Utilisateur admin, Long id, String statut, String motif);

    Mono<Pharmacie> majInfos(Utilisateur pharmacien, InfosPharmacie infos);

    /**
     * Photos (3 emplacements) : un fichier remplace la photo de son emplacement, un numéro dans
     * {@code supprimer} vide l'emplacement.
     */
    Mono<Pharmacie> majPhotos(Utilisateur pharmacien, List<FichierEnvoye> fichiers, List<Integer> supprimer);

    Mono<ResultatItineraire> itineraire(Long id, Utilisateur viewer, double lat, double lon);
}
