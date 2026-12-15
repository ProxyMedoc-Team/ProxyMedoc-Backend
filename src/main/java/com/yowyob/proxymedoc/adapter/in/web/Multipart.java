package com.yowyob.proxymedoc.adapter.in.web;

import java.util.ArrayList;
import java.util.List;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.http.codec.multipart.FormFieldPart;
import org.springframework.http.codec.multipart.Part;
import org.springframework.util.MultiValueMap;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Lecture des formulaires multipart (champs texte et fichiers, 10 Mo maximum par fichier). */
final class Multipart {

    static final int TAILLE_MAX = 10 * 1024 * 1024;
    /** Fichier absent du formulaire (estVide() = true). */
    static final FichierEnvoye AUCUN = new FichierEnvoye(null, new byte[0]);

    private Multipart() {
    }

    static String texte(MultiValueMap<String, Part> parts, String cle) {
        return parts.getFirst(cle) instanceof FormFieldPart champ ? champ.value() : null;
    }

    /** Toutes les valeurs d'un champ, y compris « 1,3 » découpé en « 1 » et « 3 ». */
    static List<String> valeurs(MultiValueMap<String, Part> parts, String cle) {
        List<String> out = new ArrayList<>();
        for (Part p : parts.getOrDefault(cle, List.of())) {
            if (p instanceof FormFieldPart champ) {
                for (String v : champ.value().split(",")) {
                    if (!v.isBlank()) out.add(v.trim());
                }
            }
        }
        return out;
    }

    static Mono<FichierEnvoye> fichier(MultiValueMap<String, Part> parts, String cle) {
        return parts.getFirst(cle) instanceof FilePart f ? lire(f) : Mono.just(AUCUN);
    }

    static Mono<List<FichierEnvoye>> fichiers(MultiValueMap<String, Part> parts, String cle) {
        return Flux.fromIterable(parts.getOrDefault(cle, List.of()))
                .filter(FilePart.class::isInstance)
                .concatMap(p -> lire((FilePart) p))
                .filter(f -> !f.estVide())
                .collectList();
    }

    private static Mono<FichierEnvoye> lire(FilePart part) {
        if (part.filename() == null || part.filename().isBlank()) {
            return Mono.just(AUCUN);
        }
        return DataBufferUtils.join(part.content(), TAILLE_MAX)
                .map(buffer -> {
                    byte[] octets = new byte[buffer.readableByteCount()];
                    buffer.read(octets);
                    DataBufferUtils.release(buffer);
                    return new FichierEnvoye(part.filename(), octets);
                })
                .defaultIfEmpty(AUCUN)
                .onErrorMap(DataBufferLimitException.class, e -> new FichierTropVolumineuxException());
    }

    /** Traduit en HTTP 413. */
    static class FichierTropVolumineuxException extends RuntimeException {
        FichierTropVolumineuxException() {
            super("Fichier trop volumineux (10 Mo maximum par fichier)");
        }
    }
}
