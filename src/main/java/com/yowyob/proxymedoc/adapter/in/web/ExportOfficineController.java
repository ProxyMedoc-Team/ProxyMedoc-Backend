package com.yowyob.proxymedoc.adapter.in.web;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.ExportsOfficineUseCase;
import reactor.core.publisher.Mono;

/** Bloc 7 — CNF-03 : exports CSV de l'officine du contexte actif (titulaire). */
@RestController
@RequestMapping("/api/officine/exports")
public class ExportOfficineController {

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ExportsOfficineUseCase exports;
    private final UtilisateurCourant courant;

    public ExportOfficineController(ExportsOfficineUseCase exports, UtilisateurCourant courant) {
        this.exports = exports;
        this.courant = courant;
    }

    @GetMapping("/stock.csv")
    public Mono<ResponseEntity<byte[]>> stock() {
        return courant.requis().flatMap(exports::stockCsv).map(csv -> fichier(csv, "stock"));
    }

    /** ?du=AAAA-MM-JJ&au=AAAA-MM-JJ (bornes incluses, facultatives). */
    @GetMapping("/recus.csv")
    public Mono<ResponseEntity<byte[]>> recus(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        return courant.requis().flatMap(u -> exports.recusCsv(u, du, au)).map(csv -> fichier(csv, "recus"));
    }

    private static ResponseEntity<byte[]> fichier(String csv, String nom) {
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"proxymedoc-" + nom + "-" + LocalDate.now() + ".csv\"")
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
