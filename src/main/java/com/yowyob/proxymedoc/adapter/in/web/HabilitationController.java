package com.yowyob.proxymedoc.adapter.in.web;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.HabilitationsUseCase;
import com.yowyob.proxymedoc.domain.model.TypeHabilitation;
import reactor.core.publisher.Mono;

/** Bloc 1 — IDN-04 : un médecin ou un pharmacien titulaire demande son habilitation. */
@RestController
@RequestMapping("/api/habilitations")
public class HabilitationController {

    private final HabilitationsUseCase habilitations;
    private final UtilisateurCourant courant;

    public HabilitationController(HabilitationsUseCase habilitations, UtilisateurCourant courant) {
        this.habilitations = habilitations;
        this.courant = courant;
    }

    /**
     * Multipart : numero (n° d'inscription à l'Ordre), pieces (1 à 3 fichiers PDF/JPG/PNG), type
     * facultatif (MEDECIN ou PHARMACIEN_TITULAIRE, déduit du rôle du compte).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<Map<String, Object>> demander(ServerWebExchange exchange) {
        return exchange.getMultipartData().flatMap(parts -> {
            TypeHabilitation type;
            try {
                type = type(Multipart.texte(parts, "type"));
            } catch (IllegalArgumentException e) {
                return Mono.error(e);
            }
            String numero = Multipart.texte(parts, "numero");
            return Multipart.fichiers(parts, "pieces")
                    .flatMap(pieces -> courant.requis().flatMap(u -> habilitations.demander(u, type, numero, pieces)))
                    .map(h -> Payloads.habilitation(h, null, false));
        });
    }

    /** Les habilitations du compte connecté, la plus récente d'abord. */
    @GetMapping("/me")
    public Mono<List<Map<String, Object>>> miennes() {
        return courant.requis().flatMap(habilitations::miennes)
                .map(l -> l.stream().map(h -> Payloads.habilitation(h, null, false)).toList());
    }

    private static TypeHabilitation type(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        try {
            return TypeHabilitation.valueOf(valeur.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("type doit valoir MEDECIN ou PHARMACIEN_TITULAIRE");
        }
    }
}
