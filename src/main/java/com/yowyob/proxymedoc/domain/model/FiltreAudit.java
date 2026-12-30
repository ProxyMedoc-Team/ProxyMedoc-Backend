package com.yowyob.proxymedoc.domain.model;

import java.time.Instant;

/**
 * AUD-03 : critères de lecture du journal. Tous facultatifs et cumulés (ET) ; le périmètre imposé
 * par le rôle du lecteur (ses actions, son officine) s'y ajoute toujours.
 *
 * @param du début inclus
 * @param au fin exclue
 */
public record FiltreAudit(String acteurId, String objetType, String objetId, String contexteType, String contexteId,
                          Instant du, Instant au) {

    /** Ajoute (ET) une contrainte de périmètre : acteur ou contexte imposé. */
    public FiltreAudit limiteA(String acteur, String typeContexte, String idContexte) {
        return new FiltreAudit(acteur != null ? acteur : acteurId, objetType, objetId,
                typeContexte != null ? typeContexte : contexteType, idContexte != null ? idContexte : contexteId, du, au);
    }
}
