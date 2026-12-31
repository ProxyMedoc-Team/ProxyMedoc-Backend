package com.yowyob.proxymedoc.adapter.in.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.service.SuiviReservationService;
import reactor.core.publisher.Mono;

@RestController
public class RecuPdfController {

    private final SuiviReservationService suivi;
    private final UtilisateurCourant courant;

    public RecuPdfController(SuiviReservationService suivi, UtilisateurCourant courant) {
        this.suivi = suivi;
        this.courant = courant;
    }

    /** Mêmes droits que la consultation du reçu : celui d'un tiers est introuvable. */
    @GetMapping("/api/recus/{id:[0-9]+}/pdf")
    public Mono<ResponseEntity<byte[]>> pdf(@PathVariable("id") Long id) {
        return courant.requis()
                .flatMap(u -> suivi.recu(id, u))
                .map(recu -> ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_PDF)
                        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                                .filename(recu.get("numero") + ".pdf").build().toString())
                        .header(HttpHeaders.CACHE_CONTROL, "no-store")
                        .body(RecuPdf.ecrire(texte(recu))));
    }

    @SuppressWarnings("unchecked")
    private static List<String> texte(Map<String, Object> r) {
        List<String> t = new ArrayList<>();
        t.add("ProxyMédoc - Reçu " + r.get("numero"));
        if (r.get("annule_le") != null) {
            t.add("*** REÇU ANNULÉ ***");
        }
        t.add("");
        t.add("Officine   : " + r.get("pharmacie_nom"));
        t.add("Date       : " + String.valueOf(r.get("emis_le")).replace('T', ' '));
        if (r.get("code_ordonnance") != null) {
            t.add("Ordonnance : " + r.get("code_ordonnance"));
        }
        t.add("");
        for (Map<String, Object> l : (List<Map<String, Object>>) r.get("lignes")) {
            String unite = l.get("unite_vente") == null ? "" : " " + l.get("unite_vente");
            t.add(l.get("produit") + " : " + l.get("quantite") + unite + " x " + l.get("prix_unitaire") + " XAF");
        }
        t.add("");
        t.add("Total      : " + r.get("montant") + " XAF");
        t.add("Règlement  : " + r.get("mode_reglement"));
        if (r.get("reference") != null) {
            t.add("Référence  : " + r.get("reference"));
        }
        return t;
    }
}
