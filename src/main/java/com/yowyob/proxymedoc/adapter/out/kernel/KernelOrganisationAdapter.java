package com.yowyob.proxymedoc.adapter.out.kernel;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import com.yowyob.proxymedoc.application.port.out.OrganisationKernelPort;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import reactor.core.publisher.Mono;

/**
 * Crée l'organisation Kernel d'une pharmacie (POST /api/organizations), au nom du pharmacien.
 * Le champ obligatoire businessActorId est lu dans son profil Kernel (GET /api/users/me).
 * Sans clé Kernel, ne fait rien.
 */
@Component
public class KernelOrganisationAdapter implements OrganisationKernelPort {

    private static final Duration DELAI = Duration.ofSeconds(15);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final WebClient kernel;
    private final boolean actif;

    public KernelOrganisationAdapter(WebClient kernelWebClient, @Value("${yowyob.kernel.api-key:}") String cle) {
        this.kernel = kernelWebClient;
        this.actif = cle != null && !cle.isBlank();
    }

    @Override
    public Mono<UUID> creer(Pharmacie pharmacie, String bearer) {
        if (!actif || bearer == null) {
            return Mono.empty();
        }
        return kernel.get().uri("/api/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .retrieve().bodyToMono(JSON).timeout(DELAI)
                .flatMap(moi -> {
                    Map<?, ?> data = moi.get("data") instanceof Map<?, ?> d ? d : Map.of();
                    Object acteur = data.get("businessActorId") != null ? data.get("businessActorId") : data.get("actorId");
                    if (acteur == null) {
                        return Mono.empty();
                    }
                    Map<String, Object> corps = new HashMap<>();
                    corps.put("businessActorId", acteur.toString());
                    corps.put("code", "PHARMACIE-" + pharmacie.getId());
                    corps.put("service", "PHARMACY");
                    corps.put("shortName", pharmacie.getNom());
                    corps.put("longName", pharmacie.getNom());
                    corps.put("isIndividualBusiness", false);
                    if (pharmacie.getNumeroLicence() != null) {
                        corps.put("businessRegistrationNumber", pharmacie.getNumeroLicence());
                    }
                    return kernel.post().uri("/api/organizations")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                            .bodyValue(corps)
                            .retrieve().bodyToMono(JSON).timeout(DELAI);
                })
                .flatMap(reponse -> reponse.get("data") instanceof Map<?, ?> d && d.get("id") != null
                        ? Mono.just(UUID.fromString(d.get("id").toString()))
                        : Mono.empty());
    }
}
