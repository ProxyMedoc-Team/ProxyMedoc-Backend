package com.yowyob.proxymedoc.adapter.in.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.MajProfil;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** Bloc 1 — IDN-03 : profil minimal du patient (aucune donnée médicale). */
@RestController
@RequestMapping("/api/patients")
public class PatientController {

    private final ProfilsUseCase profils;
    private final UtilisateurCourant courant;

    public PatientController(ProfilsUseCase profils, UtilisateurCourant courant) {
        this.profils = profils;
        this.courant = courant;
    }

    /** Champs modifiables : null (ou absent) = inchangé, "" = effacé ; dateNaissance au format AAAA-MM-JJ. */
    public record ProfilRequest(String nom, String prenom, String telephone, String dateNaissance) {
    }

    @GetMapping("/me")
    public Mono<Map<String, Object>> moi() {
        return courant.requis().map(PatientController::profil);
    }

    @PutMapping("/me")
    public Mono<Map<String, Object>> maj(@RequestBody ProfilRequest r) {
        return courant.requis()
                .flatMap(u -> profils.majProfilPatient(u, new MajProfil(r.nom(), r.prenom(), r.telephone(), r.dateNaissance())))
                .map(PatientController::profil);
    }

    private static Map<String, Object> profil(Utilisateur u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("nom", u.getNom());
        m.put("prenom", u.getPrenom());
        m.put("email", u.getEmail());
        m.put("telephone", u.getTelephone());
        m.put("dateNaissance", u.getDateNaissance());
        m.put("dateInscription", u.getDateInscription());
        return m;
    }
}
