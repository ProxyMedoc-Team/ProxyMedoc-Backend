package com.yowyob.proxymedoc.adapter.in.web;

import java.util.Locale;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corps des changements de statut : {"statut": "...", "motif": "..."}. */
public record StatutRequest(
        @NotBlank(message = "Le statut est requis") String statut,
        @Size(max = 255, message = "Le motif ne doit pas dépasser 255 caractères") String motif) {

    /** Statut en majuscules, converti dans l'énumération demandée (400 si inconnu). */
    public <E extends Enum<E>> E en(Class<E> type) {
        try {
            return Enum.valueOf(type, statut.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Statut invalide : " + statut);
        }
    }
}
