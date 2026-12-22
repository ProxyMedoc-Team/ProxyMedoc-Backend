package com.yowyob.proxymedoc.application.port.in;

import java.util.List;
import java.util.UUID;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.OffreDetaillee;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Correspondance des médicaments d'un catalogue à l'autre ({@link com.yowyob.proxymedoc.domain.model.CleProduit}).
 * Une ligne d'ordonnance désigne le médicament d'une officine précise ; quand l'ordonnance est
 * transmise à une autre officine, on cherche dans son catalogue l'offre du même produit.
 *
 * <p>Seules les offres <b>actives</b> sont retenues. Si plusieurs fiches correspondent (doublons
 * anciens), la fiche désignée par la ligne est préférée, puis la plus ancienne.
 */
public interface CorrespondancesUseCase {

    /** Une ligne et l'offre correspondante de l'officine, ou {@code offre == null} s'il n'y en a pas. */
    record Correspondance(LignePrescription ligne, OffreDetaillee offre) {
    }

    /** L'offre de cette officine qui correspond à la ligne, ou vide (bloc 4 : réservation sur ordonnance). */
    Mono<OffreDetaillee> offreCorrespondante(Long pharmacieId, LignePrescription ligne);

    /**
     * Pour l'officine du contexte actif, à qui l'ordonnance est transmise : chaque ligne avec son
     * offre correspondante. 403 hors contexte officine ; 404 si l'ordonnance ne lui est pas transmise.
     */
    Mono<List<Correspondance>> correspondances(UUID prescriptionId, Utilisateur officine);
}
