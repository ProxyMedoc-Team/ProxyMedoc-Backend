package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/** REG-01 : paiement encaissé à l'officine, en XAF. */
public record Reglement(long montant, ModeReglement mode, String reference,
                        Long encaissePar, LocalDateTime encaisseLe) {

    public Reglement {
        if (montant < 0) {
            throw new IllegalArgumentException("Le montant ne peut pas être négatif");
        }
        if (mode == null) {
            throw new IllegalArgumentException("Le mode de règlement est requis");
        }
        if (encaissePar == null || encaisseLe == null) {
            throw new IllegalArgumentException("L'encaisseur et la date sont requis");
        }
    }
}
