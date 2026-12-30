package com.yowyob.proxymedoc.adapter.in.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.FichiersUseCase;
import reactor.core.publisher.Mono;

/** TEC-03 : lien temporaire vers un fichier privé, puis téléchargement par ce lien. */
@RestController
@RequestMapping("/api/fichiers")
public class FichierController {

    private final FichiersUseCase fichiers;
    private final UtilisateurCourant courant;

    public FichierController(FichiersUseCase fichiers, UtilisateurCourant courant) {
        this.fichiers = fichiers;
        this.courant = courant;
    }

    /**
     * Connecté. {@code id} : ordonnance-{id}, habilitation-{id}-{numero}, pharmacie-{id}-agrement ou
     * pharmacie-{id}-rc. Réponse { url, expireLe } ; 404 si le fichier n'existe pas ou n'est pas le sien.
     */
    @GetMapping("/{id}/lien")
    public Mono<Map<String, Object>> lien(@PathVariable String id) {
        return courant.requis().flatMap(u -> fichiers.lien(u, id)).map(l -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("url", l.url());
            m.put("expireLe", l.expireLe());
            return m;
        });
    }

    /** Public : le jeton signé et non expiré tient lieu d'autorisation ; jamais mis en cache. */
    @GetMapping("/telecharger")
    public Mono<ResponseEntity<byte[]>> telecharger(@RequestParam String jeton) {
        return fichiers.telecharger(jeton).map(f -> ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore())
                .body(f.contenu()));
    }
}
