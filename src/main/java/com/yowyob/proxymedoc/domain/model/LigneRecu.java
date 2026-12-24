package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/**
 * Un reçu tel que les exports du bloc 7 le lisent (CNF-01, CNF-03). Le bloc 4 (REG-*) produit les
 * reçus ; il les expose sous cette forme par {@code RecusPort}. Prix en XAF entiers.
 */
public record LigneRecu(String numero, LocalDateTime emisLe, Long pharmacieId, String pharmacieNom, Long patientId,
                        Long reservationId, String produit, int quantite, long prixUnitaire, long montant) {
}
