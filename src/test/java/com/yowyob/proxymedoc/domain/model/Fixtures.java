package com.yowyob.proxymedoc.domain.model;

/** Objets de test partagés. */
public final class Fixtures {

    private Fixtures() {
    }

    public static Utilisateur patient(long id) {
        Utilisateur u = new Utilisateur();
        u.setId(id);
        u.setRole(Role.PATIENT);
        u.setPrenom("Awa");
        u.setNom("Patient" + id);
        u.setEmail("patient" + id + "@test.cm");
        return u;
    }

    public static Utilisateur pharmacien(long id, Long pharmacieId) {
        Utilisateur u = new Utilisateur();
        u.setId(id);
        u.setRole(Role.PHARMACIE);
        u.setPharmacieId(pharmacieId);
        u.setNom("Pharmacien" + id);
        u.setEmail("pharma" + id + "@test.cm");
        return u;
    }

    public static Utilisateur medecin(long id) {
        Utilisateur u = new Utilisateur();
        u.setId(id);
        u.setRole(Role.MEDECIN);
        u.setPrenom("Paul");
        u.setNom("Medecin" + id);
        u.setEmail("medecin" + id + "@test.cm");
        return u;
    }

    public static ProduitReference produit(long id, String denomination) {
        return new ProduitReference(id, denomination, "comprimé", "500 mg", true);
    }

    public static Utilisateur admin(long id) {
        Utilisateur u = new Utilisateur();
        u.setId(id);
        u.setRole(Role.ADMIN);
        u.setEmail("admin@test.cm");
        return u;
    }

    public static Pharmacie pharmacie(long id, StatutPharmacie statut) {
        Pharmacie p = new Pharmacie();
        p.setId(id);
        p.setNom("Pharmacie " + id);
        p.setStatut(statut);
        p.setLatitude(3.8667);
        p.setLongitude(11.5167);
        return p;
    }

    public static Medicament medicament(long id, Long pharmacieId, String denomination, String dosage) {
        Medicament m = new Medicament();
        m.setId(id);
        m.setPharmacieId(pharmacieId);
        m.setDenomination(denomination);
        m.setDosage(dosage);
        m.setExigeOrdonnance(false);
        return m;
    }

    public static Stock stock(long id, Long medicamentId, Long pharmacieId, int quantite, int prix) {
        Stock s = Stock.nouveau(medicamentId, pharmacieId);
        s.setId(id);
        s.setQuantiteDisponible(quantite);
        s.setPrixUnitaire(prix);
        return s;
    }
}
