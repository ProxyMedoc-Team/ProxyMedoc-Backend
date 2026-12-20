package com.yowyob.proxymedoc.domain.model;

/**
 * Bloc 1 — IDN-08 : compte vu dans le contexte qu'il a choisi. {@link #getRole()} et
 * {@link #getPharmacieId()} donnent le rôle et l'officine effectifs (ceux que vérifient les règles
 * d'accès) ; {@link #roleDuCompte()} et {@link #pharmacieDuCompte()} gardent ceux du compte, seuls
 * enregistrés.
 */
public final class UtilisateurEnContexte extends Utilisateur {

    private final Role roleDuCompte;
    private final Long pharmacieDuCompte;
    private final RoleOfficine roleDansOfficine;

    UtilisateurEnContexte(Utilisateur compte, Role roleEffectif, Long pharmacieEffective, RoleOfficine roleDansOfficine) {
        copierDepuis(compte);
        this.roleDuCompte = compte.roleDuCompte();
        this.pharmacieDuCompte = compte.pharmacieDuCompte();
        this.roleDansOfficine = roleEffectif == Role.PHARMACIE ? roleDansOfficine : null;
        setRole(roleEffectif);
        setPharmacieId(roleEffectif == Role.PHARMACIE ? pharmacieEffective : null);
    }

    @Override
    public RoleOfficine roleOfficine() {
        return roleDansOfficine;
    }

    @Override
    public Role roleDuCompte() {
        return roleDuCompte;
    }

    @Override
    public Long pharmacieDuCompte() {
        return pharmacieDuCompte;
    }

    @Override
    public Utilisateur enContexte(Role roleEffectif, Long pharmacieEffective, RoleOfficine roleDansOfficine) {
        throw new IllegalStateException("Déjà vu dans un contexte");
    }
}
