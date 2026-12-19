package com.yowyob.proxymedoc.adapter.in.web;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import com.yowyob.proxymedoc.application.port.in.CatalogueUseCase.FicheMedicament;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase.GardeDetaillee;
import com.yowyob.proxymedoc.application.port.in.HorairesUseCase.Horaires;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.OffreDetaillee;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.ResultatMouvement;
import com.yowyob.proxymedoc.application.port.in.OrdonnancesUseCase.OrdonnanceDetaillee;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.in.PrescriptionsUseCase.PrescriptionDetaillee;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase.LigneCatalogue;
import com.yowyob.proxymedoc.application.port.in.PharmaciesUseCase.PharmacieDetaillee;
import com.yowyob.proxymedoc.application.port.in.ReservationsUseCase.ReservationDetaillee;
import com.yowyob.proxymedoc.domain.model.LignePrescription;
import com.yowyob.proxymedoc.domain.model.EtatOuverture;
import com.yowyob.proxymedoc.domain.model.Garde;
import com.yowyob.proxymedoc.domain.model.HoraireException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.domain.model.Notification;
import com.yowyob.proxymedoc.domain.model.Ordonnance;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Prescription;
import com.yowyob.proxymedoc.domain.model.PlageHoraire;
import com.yowyob.proxymedoc.domain.model.Reservation;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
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

    /** Pharmacie avec son catalogue (« meds ») vue par le public : /{id}/details, /with-stocks. */
    static Map<String, Object> pharmacie(PharmacieDetaillee d) {
        return pharmacie(d, false);
    }

    /**
     * Pharmacie avec son catalogue. {@code vueOfficine} : l'officine elle-même (/me) voit ses
     * quantités exactes ; le public ne voit qu'un indicateur (STK-04).
     */
    static Map<String, Object> pharmacie(PharmacieDetaillee d, boolean vueOfficine) {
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
        m.put("meds", d.catalogue().stream().map(l -> medicament(l, d.complet())).toList());
        return m;
    }

    /**
     * Un médicament tel que vendu par une pharmacie (format historique du frontend). « stock » vaut
     * le physique pour l'officine elle-même (complet) et le disponible (physique − réservé) pour le
     * public, qui reçoit aussi l'indicateur STK-04.
     */
    static Map<String, Object> medicament(LigneCatalogue l, boolean complet) {
        Medicament med = l.medicament();
        Stock s = l.stock();
        Map<String, Object> m = new HashMap<>();
        m.put("id", med.getId());
        m.put("nom", med.getDenomination());
        m.put("denomination", med.getDenomination());
        m.put("prix", prix(s));
        m.put("stock", complet ? s.physique() : s.disponible());
        m.put("indicateur", s.indicateur().name());
        m.put("dateMaj", s.getMajLe());
        if (complet) {
            m.put("disponible", s.disponible());
            m.put("bloque", s.bloque());
            m.put("seuilAlerte", s.seuil());
            m.put("publiee", s.estPubliee());
            m.put("delivrable", s.estDelivrable());
            m.put("active", s.estActive());
        }
        m.put("description", med.getDescription());
        m.put("dispo", s.estDisponible());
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
        m.put("doublonSuspect", o.estDoublonSuspect());
        m.put("resultatVerification", o.getResultatVerification() != null ? o.getResultatVerification().name() : null);
        m.put("motifVerification", o.getMotifVerification());
        m.put("dateVerification", o.getDateVerification());
        m.put("prescriptionId", d.prescriptionId());
        return m;
    }

    /** Liste paginée (TEC-02) : { contenu[], page, taille, total, pages }, page à partir de 0. */
    static <T> Map<String, Object> page(Page<T> page, Function<T, Map<String, Object>> element) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("contenu", page.contenu().stream().map(element).toList());
        m.put("page", page.page());
        m.put("taille", page.taille());
        m.put("total", page.total());
        m.put("pages", page.pages());
        return m;
    }

    /**
     * Ordonnance numérique avec ses lignes et le reliquat de chacune (ORD-03, ORD-07). La
     * {@code version} est à renvoyer dans les commandes (409 CONFLIT_VERSION si elle a changé).
     */
    static Map<String, Object> prescription(PrescriptionDetaillee d) {
        Prescription p = d.prescription();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("code", p.getCode());
        m.put("statut", d.etat().name());
        m.put("version", p.getVersion());
        m.put("origine", p.getOrigine() != null ? p.getOrigine().name() : null);
        m.put("medecinId", p.getMedecinId());
        m.put("medecinNom", d.medecinNom());
        m.put("patientId", p.getPatientId());
        m.put("patientNom", d.patientNom());
        m.put("dateCreation", p.getDateCreation());
        m.put("dateEmission", p.getDateEmission());
        m.put("dateExpiration", p.getDateExpiration());
        m.put("motifAnnulation", p.getMotifAnnulation());
        m.put("empreinte", p.getEmpreinte());
        m.put("mention", p.mention());
        m.put("signature", p.getEmpreinte() == null ? null : Prescription.MENTION_SIGNATURE);
        m.put("remplaceId", p.getRemplaceId());
        m.put("remplaceeParId", p.getRemplaceeParId());
        m.put("ordonnancePapierId", p.getOrdonnancePapierId());
        m.put("lignes", d.lignes().stream().map(Payloads::lignePrescription).toList());
        if (d.partageActif() != null) {
            Map<String, Object> partage = new LinkedHashMap<>();
            partage.put("pharmacieId", d.partageActif().getPharmacieId());
            partage.put("pharmacieNom", d.pharmacieNom());
            partage.put("depuis", d.partageActif().getDateDebut());
            m.put("partage", partage);
        } else {
            m.put("partage", null);
        }
        return m;
    }

    private static Map<String, Object> lignePrescription(LignePrescription l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", l.getId());
        m.put("ordre", l.getOrdre());
        m.put("referentielId", l.getReferentielId());
        m.put("denomination", l.getDenomination());
        m.put("forme", l.getForme());
        m.put("dosage", l.getDosage());
        m.put("posologie", l.getPosologie());
        m.put("duree", l.getDuree());
        m.put("quantitePrescrite", l.prescrite());
        m.put("unite", l.getUnite());
        m.put("quantiteEngagee", l.engagee());
        m.put("quantiteDelivree", l.delivree());
        m.put("reliquat", l.reliquat());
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
        m.put("med", medicament(new LigneCatalogue(e.offre().medicament(), e.offre().stock()), false));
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

    /** Prix en francs CFA (XAF) entiers. */
    static Long prix(Stock s) {
        return s.getPrixUnitaire() == null ? null : s.getPrixUnitaire().longValue();
    }

    /** STK-01 : une offre vue par son officine (quantités exactes). */
    static Map<String, Object> offreOfficine(OffreDetaillee o) {
        Medicament med = o.medicament();
        Stock s = o.stock();
        Map<String, Object> m = new HashMap<>();
        m.put("id", med.getId());
        m.put("medicamentId", med.getId());
        m.put("stockId", s.getId());
        m.put("denomination", med.getDenomination());
        m.put("categorie", med.getCategorie());
        m.put("dosage", med.getDosage());
        m.put("formeGalenique", med.getFormeGalenique());
        m.put("description", med.getDescription());
        m.put("exigeOrdonnance", Boolean.TRUE.equals(med.getExigeOrdonnance()));
        m.put("imageUrl", med.getImageUrl());
        m.put("noticeUrl", med.getNoticeUrl());
        m.put("prix", prix(s));
        m.put("prixMaj", s.getPrixMaj());
        m.put("physique", s.physique());
        m.put("bloque", s.bloque());
        m.put("disponible", s.disponible());
        m.put("seuilAlerte", s.seuil());
        m.put("sousSeuil", s.estSousSeuil());
        m.put("indicateur", s.indicateur().name());
        m.put("publiee", s.estPubliee());
        m.put("delivrable", s.estDelivrable());
        m.put("active", s.estActive());
        m.put("dateMaj", s.getMajLe());
        return m;
    }

    /** STK-04 : une offre vue du public — jamais la quantité exacte. */
    static Map<String, Object> offrePublique(OffreDetaillee o) {
        Medicament med = o.medicament();
        Stock s = o.stock();
        Map<String, Object> m = new HashMap<>();
        m.put("id", med.getId());
        m.put("medicamentId", med.getId());
        m.put("pharmacieId", s.getPharmacieId());
        m.put("denomination", med.getDenomination());
        m.put("categorie", med.getCategorie());
        m.put("dosage", med.getDosage());
        m.put("formeGalenique", med.getFormeGalenique());
        m.put("exigeOrdonnance", Boolean.TRUE.equals(med.getExigeOrdonnance()));
        m.put("imageUrl", med.getImageUrl());
        m.put("prix", prix(s));
        m.put("indicateur", s.indicateur().name());
        m.put("reservable", s.estDisponible());
        m.put("dateMaj", s.getMajLe());
        return m;
    }

    static Map<String, Object> mouvement(MouvementStock mv) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", mv.getId());
        m.put("medicamentId", mv.getMedicamentId());
        m.put("type", mv.getType() != null ? mv.getType().name() : null);
        m.put("quantite", mv.getQuantite());
        m.put("physiqueAvant", mv.getPhysiqueAvant());
        m.put("physiqueApres", mv.getPhysiqueApres());
        m.put("motif", mv.getMotif());
        m.put("auteurId", mv.getAuteurId());
        m.put("date", mv.getDateMouvement());
        return m;
    }

    static Map<String, Object> resultatMouvement(ResultatMouvement r) {
        Map<String, Object> m = new HashMap<>();
        m.put("mouvement", mouvement(r.mouvement()));
        m.put("offre", offreOfficine(r.offre()));
        m.put("alerte", r.alerte());
        return m;
    }

    /**
     * PHA-04 : ajoute l'état calculé (OUVERTE, FERMEE, DE_GARDE, INCONNU). Les clés historiques
     * « garde » / « estDeGarde » reflètent désormais une garde VALIDÉE en cours (PHA-03), plus la
     * simple déclaration de l'officine.
     */
    static Map<String, Object> avecEtat(Map<String, Object> m, EtatOuverture etat) {
        EtatOuverture e = etat == null ? EtatOuverture.INCONNU : etat;
        m.put("etat", e.name());
        if (m.containsKey("garde")) {
            m.put("garde", e == EtatOuverture.DE_GARDE);
        }
        if (m.containsKey("estDeGarde")) {
            m.put("estDeGarde", e == EtatOuverture.DE_GARDE);
        }
        return m;
    }

    /** REC-01 / REC-02 : une offre trouvée, sans quantité exacte (STK-04). */
    static Map<String, Object> resultatRecherche(OffreClassee e, EtatOuverture etat) {
        Pharmacie p = e.offre().pharmacie();
        Medicament med = e.offre().medicament();
        Stock s = e.offre().stock();
        Map<String, Object> m = new HashMap<>();
        m.put("medicamentId", med.getId());
        m.put("denomination", med.getDenomination());
        m.put("dosage", med.getDosage());
        m.put("formeGalenique", med.getFormeGalenique());
        m.put("categorie", med.getCategorie());
        m.put("exigeOrdonnance", Boolean.TRUE.equals(med.getExigeOrdonnance()));
        m.put("imageUrl", med.getImageUrl());
        m.put("prix", prix(s));
        m.put("indicateur", s.indicateur().name());
        m.put("dateMaj", s.getMajLe());
        m.put("dosageCorrespond", e.dosageMatch());
        m.put("pharmacieId", p.getId());
        m.put("pharmacieNom", p.getNom());
        m.put("quartier", p.getQuartier());
        m.put("adresseComplete", p.adresseComplete(true));
        m.put("telephone", p.getTelephone());
        m.put("latitude", p.getLatitude());
        m.put("longitude", p.getLongitude());
        String source = e.distanceSource();
        boolean connue = "ors".equals(source) || "haversine".equals(source);
        m.put("distanceKm", connue ? Math.round(e.distance() * 100) / 100.0 : null);
        m.put("distanceType", "ors".equals(source) ? "route" : "haversine".equals(source) ? "vol_oiseau" : null);
        m.put("score", e.score());
        m.put("etat", (etat == null ? EtatOuverture.INCONNU : etat).name());
        return m;
    }

    static Map<String, Object> horaires(Horaires h) {
        Map<String, Object> m = new HashMap<>();
        m.put("pharmacieId", h.pharmacieId());
        m.put("etat", h.etat().name());
        m.put("semaine", h.semaine().stream().map(Payloads::plage).toList());
        m.put("exceptions", h.exceptions().stream().map(Payloads::exception).toList());
        m.put("gardes", h.gardes().stream().map(g -> garde(g, null)).toList());
        return m;
    }

    static Map<String, Object> plage(PlageHoraire p) {
        Map<String, Object> m = new HashMap<>();
        m.put("jour", p.getJour());
        m.put("ouverture", p.getOuverture());
        m.put("fermeture", p.getFermeture());
        return m;
    }

    static Map<String, Object> exception(HoraireException e) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", e.getId());
        m.put("date", e.getDateJour());
        m.put("fermee", e.estFermee());
        m.put("ouverture", e.getOuverture());
        m.put("fermeture", e.getFermeture());
        m.put("libelle", e.getLibelle());
        return m;
    }

    static Map<String, Object> garde(Garde g, String pharmacieNom) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", g.getId());
        m.put("pharmacieId", g.getPharmacieId());
        if (pharmacieNom != null) {
            m.put("pharmacieNom", pharmacieNom);
        }
        m.put("debut", g.getDebut());
        m.put("fin", g.getFin());
        m.put("statut", g.getStatut() != null ? g.getStatut().name() : null);
        m.put("motifRejet", g.getMotifRejet());
        m.put("dateDemande", g.getDateDemande());
        m.put("dateDecision", g.getDateDecision());
        return m;
    }

    static Map<String, Object> garde(GardeDetaillee d) {
        return garde(d.garde(), d.pharmacieNom());
    }

    static List<Map<String, Object>> offres(List<OffreClassee> liste) {
        return liste.stream().map(Payloads::offre).toList();
    }
}
