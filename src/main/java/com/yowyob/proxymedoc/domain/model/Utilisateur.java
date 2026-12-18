package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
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
}
