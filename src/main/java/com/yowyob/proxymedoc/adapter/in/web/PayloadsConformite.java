package com.yowyob.proxymedoc.adapter.in.web;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.yowyob.proxymedoc.application.port.in.ConformiteUseCase.ExportPatient;
import com.yowyob.proxymedoc.domain.model.DemandeEffacement;
import com.yowyob.proxymedoc.domain.model.LigneRecu;
import com.yowyob.proxymedoc.domain.model.Signalement;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/** Réponses du bloc 7 (administration et conformité). */
final class PayloadsConformite {

    /** Version du format d'export : à incrémenter si sa forme change. */
    static final int FORMAT_EXPORT = 1;

    private PayloadsConformite() {
    }

    /** CNF-01 : tout ce que ProxyMédoc garde sur le patient. */
    static Map<String, Object> export(ExportPatient e, LocalDateTime genereLe) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT_EXPORT);
        m.put("genereLe", genereLe);
        m.put("profil", profil(e.profil()));
        m.put("ordonnances", e.ordonnances().stream().map(Payloads::prescription).toList());
        m.put("ordonnancesPapier", e.ordonnancesPapier().stream().map(Payloads::ordonnance).toList());
        m.put("reservations", e.reservations().stream().map(d -> {
            Map<String, Object> r = Payloads.reservation(d);
            r.put("messages", e.messages().getOrDefault(d.reservation().getId(), List.of()).stream()
                    .map(Payloads::message).toList());
            return r;
        }).toList());
        m.put("alertes", e.alertes().stream().map(a -> Payloads.alerte(a, genereLe)).toList());
        m.put("signalements", e.signalements().stream().map(PayloadsConformite::signalementPatient).toList());
        m.put("demandesEffacement", e.effacements().stream().map(PayloadsConformite::effacement).toList());
        m.put("notifications", e.notifications().stream().map(Payloads::notification).toList());
        m.put("recus", e.recus().stream().map(PayloadsConformite::recu).toList());
        return m;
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

    static Map<String, Object> effacement(DemandeEffacement d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("patientId", d.getPatientId());
        m.put("statut", d.getStatut());
        m.put("motifDemande", d.getMotifDemande());
        m.put("creeLe", d.getCreeLe());
        m.put("decideLe", d.getDecideLe());
        m.put("motifDecision", d.getMotifDecision());
        return m;
    }

    /** Vue du patient : son signalement et la réponse de l'officine. */
    static Map<String, Object> signalementPatient(Signalement s) {
        Map<String, Object> m = signalementCommun(s);
        m.put("pharmacieId", s.getPharmacieId());
        return m;
    }

    /** Vue de l'officine : jamais l'identité du patient (ni id, ni nom). */
    static Map<String, Object> signalementOfficine(Signalement s) {
        return signalementCommun(s);
    }

    private static Map<String, Object> signalementCommun(Signalement s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.getId());
        m.put("type", s.getType());
        m.put("offreId", s.getOffreId());
        m.put("message", s.getMessage());
        m.put("statut", s.getStatut());
        m.put("creeLe", s.getCreeLe());
        m.put("reponse", s.getReponse());
        m.put("traiteLe", s.getTraiteLe());
        return m;
    }

    static Map<String, Object> recu(LigneRecu r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("numero", r.numero());
        m.put("emisLe", r.emisLe());
        m.put("pharmacieId", r.pharmacieId());
        m.put("pharmacieNom", r.pharmacieNom());
        m.put("reservationId", r.reservationId());
        m.put("produit", r.produit());
        m.put("quantite", r.quantite());
        m.put("prixUnitaire", r.prixUnitaire());
        m.put("montant", r.montant());
        return m;
    }
}
