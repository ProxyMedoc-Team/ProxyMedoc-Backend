package com.yowyob.proxymedoc.domain.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import com.yowyob.proxymedoc.domain.model.EtatOuverture;
import com.yowyob.proxymedoc.domain.model.Garde;
import com.yowyob.proxymedoc.domain.model.HoraireException;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;

/** PHA-04 : état d'une officine à un instant donné. */
public final class CalculOuverture {

    /** Toutes les heures (horaires, gardes) sont des heures locales du Cameroun. */
    public static final ZoneId ZONE = ZoneId.of("Africa/Douala");

    private CalculOuverture() {
    }

    public static LocalDateTime maintenant() {
        return LocalDateTime.now(ZONE);
    }

    /**
     * Ordre : garde validée en cours → DE_GARDE ; exception du jour (fermé, ou ses heures) ;
     * horaires de la semaine ; sans aucun horaire renseigné → INCONNU.
     */
    public static EtatOuverture etat(LocalDateTime instant, List<PlageHoraire> semaine, HoraireException exceptionDuJour,
                                     List<Garde> gardes) {
        if (gardes != null && gardes.stream().anyMatch(g -> g.couvre(instant))) {
            return EtatOuverture.DE_GARDE;
        }
        if (exceptionDuJour != null && instant.toLocalDate().equals(exceptionDuJour.getDateJour())) {
            return exceptionDuJour.contient(instant.toLocalTime()) ? EtatOuverture.OUVERTE : EtatOuverture.FERMEE;
        }
        if (semaine == null || semaine.isEmpty()) {
            return EtatOuverture.INCONNU;
        }
        int jour = instant.getDayOfWeek().getValue();
        return semaine.stream().anyMatch(p -> p.getJour() == jour && p.contient(instant.toLocalTime()))
                ? EtatOuverture.OUVERTE
                : EtatOuverture.FERMEE;
    }
}
