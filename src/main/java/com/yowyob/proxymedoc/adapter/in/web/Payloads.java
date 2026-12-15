package com.yowyob.proxymedoc.adapter.in.web;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.yowyob.proxymedoc.application.port.in.CatalogueUseCase.FicheMedicament;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase.OrdonnanceDetaillee;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase.LigneCatalogue;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase.PharmacieDetaillee;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase.ReservationDetaillee;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Notification;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.service.ClassementOffres.OffreClassee;

/**
 * Formats JSON de l'API, identiques à ceux de l'ancien backend pour que le frontend n'ait pas à
 * changer (clés historiques : « nom », « garde », « statut » = active/suspendue/rejetee/attente...).
 */
final class Payloads {

    private Payloads() {
    }

    static String statut(StatutPharmacie statut) {
        return statut == null ? "attente" : statut.libelleFrontend();
    }

    /** Pharmacie avec son catalogue (« meds ») : /me, /{id}/details, /with-stocks. */
    static Map<String, Object> pharmacie(PharmacieDetaillee d) {
        Pharmacie p = d.pharmacie();
        Map<String, Object> m = new HashMap<>();
        m.put("id", p.getId());
        m.put("nom", p.getNom());
        m.put("adresse", p.getAdresse());
        m.put("rue", p.getRue());
        m.put("quartier", p.getQuartier());
        m.put("ville", p.getVille());
        m.put("pointRepere", p.getPointRepere());
        m.put("adresseComplete", p.adresseComplete(true));
        m.put("telephone", p.getTelephone());
        m.put("horaires", p.getHoraires());
        m.put("garde", Boolean.TRUE.equals(p.getEstDeGarde()));
        m.put("statut", statut(p.getStatut()));
        m.put("score_ia", p.getScoreIa() != null ? p.getScoreIa() : 0);
        m.put("latitude", p.getLatitude());
        m.put("longitude", p.getLongitude());
        m.put("contact", p.getContact());
        m.put("licence", p.getNumeroLicence());
        m.put("photo1Url", p.getPhoto1Url());
        m.put("photo2Url", p.getPhoto2Url());
        m.put("photo3Url", p.getPhoto3Url());
        m.put("images", p.images());
        m.put("meds", d.catalogue().stream().map(Payloads::medicament).toList());
        return m;
    }

    /** Un médicament tel que vendu par une pharmacie (prix et stock de cette pharmacie). */
    static Map<String, Object> medicament(LigneCatalogue l) {
        Medicament med = l.medicament();
        Map<String, Object> m = new HashMap<>();
        m.put("id", med.getId());
        m.put("nom", med.getDenomination());
        m.put("denomination", med.getDenomination());
        m.put("prix", l.stock().getPrixUnitaire());
        m.put("stock", l.stock().getQuantiteDisponible());
        m.put("description", med.getDescription());
        m.put("dispo", l.stock().estDisponible());
        m.put("image", med.getImageUrl());
        m.put("imageUrl", med.getImageUrl());
        m.put("noticeUrl", med.getNoticeUrl());
        m.put("categorie", med.getCategorie());
        m.put("formeGalenique", med.getFormeGalenique());
        m.put("dosage", med.getDosage());
        m.put("exigeOrdonnance", med.getExigeOrdonnance());
        return m;
    }

    /** Fiche pharmacie (liste admin, /{id}) ; les documents légaux ne sont donnés qu'à l'admin. */
    static Map<String, Object> pharmacieDto(Pharmacie p, boolean admin) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", p.getId());
        m.put("nom", p.getNom());
        m.put("adresse", p.getAdresse());
        m.put("latitude", p.getLatitude());
        m.put("longitude", p.getLongitude());
        m.put("telephone", p.getTelephone());
        m.put("statut", p.getStatut() != null ? p.getStatut().name() : null);
        m.put("horaires", p.getHoraires());
        m.put("estDeGarde", p.getEstDeGarde());
        m.put("numeroLicence", p.getNumeroLicence());
        m.put("scoreIa", p.getScoreIa());
        m.put("contact", p.getContact());
        m.put("photo1Url", p.getPhoto1Url());
        m.put("photo2Url", p.getPhoto2Url());
        m.put("photo3Url", p.getPhoto3Url());
        m.put("fichierRc", admin ? p.getFichierRc() : null);
        m.put("agrementMinsante", admin ? p.getAgrementMinsante() : null);
        return m;
    }

    static Map<String, Object> medicamentDto(FicheMedicament f) {
        Medicament med = f.medicament();
        Map<String, Object> m = new HashMap<>();
        m.put("id", med.getId());
        m.put("denomination", med.getDenomination());
        m.put("categorie", med.getCategorie());
        m.put("description", med.getDescription());
        m.put("prixUnitaire", null);
        m.put("formeGalenique", med.getFormeGalenique());
        m.put("dosage", med.getDosage());
        m.put("exigeOrdonnance", med.getExigeOrdonnance());
        m.put("imageUrl", med.getImageUrl());
        m.put("noticeUrl", med.getNoticeUrl());
        m.put("pharmacieId", med.getPharmacieId());
        m.put("pharmacieNom", f.pharmacieNom());
        return m;
    }

    static Map<String, Object> reservation(ReservationDetaillee d) {
        Reservation r = d.reservation();
        Map<String, Object> m = new HashMap<>();
        m.put("id", r.getId());
        m.put("patientId", r.getPatientId());
        m.put("medicamentId", r.getMedicamentId());
        m.put("pharmacieId", r.getPharmacieId());
        m.put("quantite", r.getQuantite());
        m.put("dateExpiration", r.getDateExpiration());
        m.put("statut", r.getStatut() != null ? r.getStatut().name() : null);
        m.put("motifRefus", r.getMotifRefus());
        m.put("medicamentNom", d.medicamentNom());
        m.put("pharmacieNom", d.pharmacieNom());
        m.put("patientNom", d.patientNom());
        m.put("dateReservation", r.getDateReservation());
        return m;
    }

    /** Le fichier n'est jamais exposé par son chemin : GET /api/ordonnances/{id}/fichier. */
    static Map<String, Object> ordonnance(OrdonnanceDetaillee d) {
        Ordonnance o = d.ordonnance();
        Map<String, Object> m = new HashMap<>();
        m.put("id", o.getId());
        m.put("dateEnvoi", o.getDateEnvoi());
        m.put("statut", o.getStatut() != null ? o.getStatut().name() : null);
        m.put("commentairePharmacie", o.getCommentairePharmacie());
        m.put("fichierDisponible", o.fichierDisponible());
        m.put("patientId", o.getPatientId());
        m.put("patientNom", d.patientNom());
        m.put("pharmacieId", o.getPharmacieId());
        m.put("pharmacieNom", d.pharmacieNom());
        return m;
    }

    static Map<String, Object> notification(Notification n) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", n.getId());
        m.put("message", n.getMessage());
        m.put("type", n.getType());
        m.put("dateEnvoi", n.getDateEnvoi());
        m.put("estLue", Boolean.TRUE.equals(n.getEstLue()));
        m.put("destinataireId", n.getDestinataireId());
        return m;
    }

    static Map<String, Object> offre(OffreClassee e) {
        Pharmacie p = e.offre().pharmacie();
        Map<String, Object> m = new HashMap<>();
        m.put("pharmacieId", p.getId());
        m.put("pharmacieNom", p.getNom());
        m.put("adresse", p.getAdresse());
        m.put("pointRepere", p.getPointRepere());
        m.put("adresseComplete", p.adresseComplete(true));
        m.put("telephone", p.getTelephone());
        m.put("horaires", p.getHoraires());
        m.put("garde", Boolean.TRUE.equals(p.getEstDeGarde()));
        m.put("statut", statut(p.getStatut()));
        m.put("score_ia", p.getScoreIa() != null ? p.getScoreIa() : 0);
        m.put("latitude", p.getLatitude());
        m.put("longitude", p.getLongitude());
        m.put("images", p.images());
        m.put("distance", e.distance());
        m.put("distanceSource", e.distanceSource());
        m.put("dosageMatch", e.dosageMatch());
        m.put("prix", e.prix());
        m.put("score", e.score());
        m.put("med", medicament(new LigneCatalogue(e.offre().medicament(), e.offre().stock())));
        return m;
    }

    static Map<String, Object> utilisateur(Utilisateur u) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", u.getId());
        m.put("role", u.getRole().name().toLowerCase(Locale.ROOT));
        String nom = u.nomAffiche();
        m.put("name", nom == null || nom.isBlank() ? "Utilisateur" : nom);
        m.put("email", u.getEmail());
        return m;
    }

    static Map<String, Object> succes(String message, String cle, Object valeur) {
        Map<String, Object> m = new HashMap<>();
        m.put("success", true);
        m.put("message", message);
        m.put(cle, valeur);
        return m;
    }

    static List<Map<String, Object>> offres(List<OffreClassee> liste) {
        return liste.stream().map(Payloads::offre).toList();
    }
}
