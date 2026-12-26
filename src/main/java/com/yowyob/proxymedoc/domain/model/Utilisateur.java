package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Profil applicatif d'un utilisateur ProxyMédoc.
 * 
 * L'identité (email, mot de passe, MFA...) est gérée par le Kernel AUTH : on ne stocke ici que le
 * lien vers le compte Kernel ({@code kernelSubject}, claim « sub » du jeton), le rôle et, pour un
 * pharmacien, la pharmacie qu'il gère.
 */
public class Utilisateur {

    private Long id;
    /** Identifiant du compte dans le Kernel (claim « sub » du JWT). */
    private String kernelSubject;
    private String email;
    private String nom;
    private String prenom;
    private String telephone;
    private Role role;
    /** Pharmacie gérée (rôle PHARMACIE uniquement). */
    private Long pharmacieId;
    private LocalDate dateInscription;
    /** IDN-03 : facultative. Aucune donnée médicale n'est stockée dans le profil. */
    private LocalDate dateNaissance;
    /** IDN-08 : contexte choisi ({@code PATIENT}, {@code OFFICINE:<id>}) ; null = contexte par défaut. */
    private String contexteActif;
    /** CNF-02 : compte anonymisé (effacement accepté) ; il ne peut plus agir. */
    private LocalDateTime anonymiseLe;

    /** Nom affiché à la place de l'identité d'un compte effacé. */
    public static final String NOM_ANONYME = "Patient supprimé";

    public static final int NOM_MAX = 100;
    private static final java.util.regex.Pattern TELEPHONE = java.util.regex.Pattern.compile("^\\+?[0-9 .-]{6,20}$");

    /**
     * IDN-03 : met à jour le profil minimal. null = inchangé ; texte vide = effacé (sauf le nom,
     * obligatoire avec le prénom). L'email reste celui du compte Yowyob : il ne se modifie pas ici.
     */
    public void majProfil(String nom, String prenom, String telephone, String dateNaissance, LocalDate aujourdHui) {
        String nouveauNom = nom == null ? this.nom : texte(nom, "Le nom");
        String nouveauPrenom = prenom == null ? this.prenom : texte(prenom, "Le prénom");
        if ((nouveauNom == null || nouveauNom.isEmpty()) && (nouveauPrenom == null || nouveauPrenom.isEmpty())) {
            throw new IllegalArgumentException("Le nom ou le prénom est requis");
        }
        String nouveauTel = this.telephone;
        if (telephone != null) {
            String t = telephone.trim();
            if (!t.isEmpty() && !TELEPHONE.matcher(t).matches()) {
                throw new IllegalArgumentException("Numéro de téléphone invalide (chiffres, espaces, + et - uniquement)");
            }
            nouveauTel = t.isEmpty() ? null : t;
        }
        LocalDate nouvelleDate = this.dateNaissance;
        if (dateNaissance != null) {
            String d = dateNaissance.trim();
            if (d.isEmpty()) {
                nouvelleDate = null;
            } else {
                try {
                    nouvelleDate = LocalDate.parse(d);
                } catch (java.time.format.DateTimeParseException e) {
                    throw new IllegalArgumentException("Date de naissance invalide (format AAAA-MM-JJ)");
                }
                if (nouvelleDate.isAfter(aujourdHui) || nouvelleDate.isBefore(aujourdHui.minusYears(130))) {
                    throw new IllegalArgumentException("Date de naissance invalide");
                }
            }
        }
        this.nom = vide(nouveauNom);
        this.prenom = vide(nouveauPrenom);
        this.telephone = nouveauTel;
        this.dateNaissance = nouvelleDate;
    }

    private static String texte(String valeur, String libelle) {
        String v = valeur.trim();
        if (v.length() > NOM_MAX) {
            throw new IllegalArgumentException(libelle + " ne doit pas dépasser " + NOM_MAX + " caractères");
        }
        return v;
    }

    private static String vide(String v) {
        return v == null || v.isEmpty() ? null : v;
    }

    public boolean estAdmin() {
        return role == Role.ADMIN;
    }

    public boolean estPatient() {
        return role == Role.PATIENT;
    }

    public boolean estMedecin() {
        return role == Role.MEDECIN;
    }

    /** Vrai si l'utilisateur est un pharmacien qui gère cette pharmacie. */
    /**
     * IDN-06 : rôle dans l'officine courante. Le profil d'un pharmacien (rôle PHARMACIE rattaché à
     * une officine) est celui du titulaire qui l'a ouverte ; un membre invité agit à travers
     * {@link UtilisateurEnContexte}. null hors officine.
     */
    public RoleOfficine roleOfficine() {
        return role == Role.PHARMACIE && pharmacieId != null ? RoleOfficine.TITULAIRE : null;
    }

    public boolean estTitulaire() {
        return roleOfficine() == RoleOfficine.TITULAIRE;
    }

    /** Rôle et officine du compte tels qu'enregistrés, indépendamment du contexte choisi. */
    public Role roleDuCompte() {
        return role;
    }

    public Long pharmacieDuCompte() {
        return pharmacieId;
    }

    /**
     * IDN-08 : le même compte vu dans un autre contexte (rôle, officine, rôle dans l'officine). La vue
     * n'est jamais enregistrée telle quelle : la persistance réécrit le rôle et l'officine du compte.
     */
    public Utilisateur enContexte(Role roleEffectif, Long pharmacieEffective, RoleOfficine roleDansOfficine) {
        return new UtilisateurEnContexte(this, roleEffectif, pharmacieEffective, roleDansOfficine);
    }

    /** Copie de tous les champs (sous-classes : vue en contexte). */
    protected void copierDepuis(Utilisateur o) {
        this.id = o.id;
        this.kernelSubject = o.kernelSubject;
        this.email = o.email;
        this.nom = o.nom;
        this.prenom = o.prenom;
        this.telephone = o.telephone;
        this.role = o.role;
        this.pharmacieId = o.pharmacieId;
        this.dateInscription = o.dateInscription;
        this.dateNaissance = o.dateNaissance;
        this.contexteActif = o.contexteActif;
        this.anonymiseLe = o.anonymiseLe;
    }

    /**
     * CNF-02 : efface l'identité du compte. L'email, unique et obligatoire en base, est remplacé par
     * une adresse non routable ; le lien au compte Yowyob est gardé pour qu'il ne puisse pas se
     * réinscrire avec un profil neuf ni réutiliser celui-ci.
     */
    public void anonymiser(LocalDateTime maintenant) {
        this.nom = NOM_ANONYME;
        this.prenom = null;
        this.email = "efface-" + id + "@anonyme.invalid";
        this.telephone = null;
        this.dateNaissance = null;
        this.contexteActif = null;
        this.anonymiseLe = maintenant;
    }

    public boolean estAnonymise() {
        return anonymiseLe != null;
    }

    public LocalDateTime getAnonymiseLe() {
        return anonymiseLe;
    }

    public void setAnonymiseLe(LocalDateTime anonymiseLe) {
        this.anonymiseLe = anonymiseLe;
    }

    public boolean gere(Long idPharmacie) {
        return role == Role.PHARMACIE && pharmacieId != null && Objects.equals(pharmacieId, idPharmacie);
    }

    /** « Prénom Nom », ou l'email à défaut. */
    public String nomAffiche() {
        String complet = ((prenom == null ? "" : prenom.trim()) + " " + (nom == null ? "" : nom.trim())).trim();
        return complet.isEmpty() ? email : complet;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getKernelSubject() {
        return kernelSubject;
    }

    public void setKernelSubject(String kernelSubject) {
        this.kernelSubject = kernelSubject;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getPrenom() {
        return prenom;
    }

    public void setPrenom(String prenom) {
        this.prenom = prenom;
    }

    public String getTelephone() {
        return telephone;
    }

    public void setTelephone(String telephone) {
        this.telephone = telephone;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public Long getPharmacieId() {
        return pharmacieId;
    }

    public void setPharmacieId(Long pharmacieId) {
        this.pharmacieId = pharmacieId;
    }

    public LocalDate getDateInscription() {
        return dateInscription;
    }

    public void setDateInscription(LocalDate dateInscription) {
        this.dateInscription = dateInscription;
    }

    public LocalDate getDateNaissance() {
        return dateNaissance;
    }

    public void setDateNaissance(LocalDate dateNaissance) {
        this.dateNaissance = dateNaissance;
    }

    public String getContexteActif() {
        return contexteActif;
    }

    public void setContexteActif(String contexteActif) {
        this.contexteActif = contexteActif;
    }
}
