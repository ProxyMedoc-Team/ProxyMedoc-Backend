package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * Bloc 1 — IDN-06 : appartenance d'un compte à une officine, avec un rôle (titulaire ou préparateur).
 * Le titulaire qui a ouvert l'officine n'a pas de ligne ici : il est porté par le profil (rôle
 * PHARMACIE et {@code pharmacieId}). L'invitation vise un email ; le compte est fixé à l'acceptation.
 */
public class MembreOfficine {

    public static final int EMAIL_MAX = 255;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private Long id;
    private Long pharmacieId;
    private Long utilisateurId;
    private String email;
    private RoleOfficine role;
    private StatutMembre statut;
    private Long invitePar;
    private LocalDateTime dateInvitation;
    private LocalDateTime dateReponse;
    private Long retirePar;
    private LocalDateTime dateRetrait;

    public static MembreOfficine inviter(Long pharmacieId, String email, RoleOfficine role, Long invitePar,
                                         LocalDateTime maintenant) {
        MembreOfficine m = new MembreOfficine();
        m.pharmacieId = Objects.requireNonNull(pharmacieId);
        m.email = normaliserEmail(email);
        m.role = role == null ? RoleOfficine.PREPARATEUR : role;
        m.statut = StatutMembre.INVITE;
        m.invitePar = invitePar;
        m.dateInvitation = maintenant;
        return m;
    }

    /** Email en minuscules, sans espaces ; 400 s'il est absent ou mal formé. */
    public static String normaliserEmail(String email) {
        String e = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        if (e.isEmpty()) {
            throw new IllegalArgumentException("L'email de la personne à inviter est requis");
        }
        if (e.length() > EMAIL_MAX || !EMAIL.matcher(e).matches()) {
            throw new IllegalArgumentException("Email invalide");
        }
        return e;
    }

    /** L'invitation est adressée à ce compte (par son id une fois accepté, sinon par son email). */
    public boolean estPour(Utilisateur u) {
        if (u == null) {
            return false;
        }
        if (utilisateurId != null) {
            return Objects.equals(utilisateurId, u.getId());
        }
        return u.getEmail() != null && email.equals(u.getEmail().trim().toLowerCase(Locale.ROOT));
    }

    public boolean estActif() {
        return statut == StatutMembre.ACTIF;
    }

    public void verifierInvitation() {
        if (statut != StatutMembre.INVITE) {
            throw new TransitionInterditeException("Cette invitation n'est plus en attente");
        }
    }

    /** Statut après un retrait par le titulaire : une invitation est annulée, un membre retiré. */
    public StatutMembre statutApresRetrait() {
        return switch (statut) {
            case INVITE -> StatutMembre.ANNULE;
            case ACTIF -> StatutMembre.RETIRE;
            default -> throw new TransitionInterditeException("Ce membre a déjà quitté l'officine");
        };
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPharmacieId() { return pharmacieId; }
    public void setPharmacieId(Long pharmacieId) { this.pharmacieId = pharmacieId; }
    public Long getUtilisateurId() { return utilisateurId; }
    public void setUtilisateurId(Long utilisateurId) { this.utilisateurId = utilisateurId; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public RoleOfficine getRole() { return role; }
    public void setRole(RoleOfficine role) { this.role = role; }
    public StatutMembre getStatut() { return statut; }
    public void setStatut(StatutMembre statut) { this.statut = statut; }
    public Long getInvitePar() { return invitePar; }
    public void setInvitePar(Long invitePar) { this.invitePar = invitePar; }
    public LocalDateTime getDateInvitation() { return dateInvitation; }
    public void setDateInvitation(LocalDateTime dateInvitation) { this.dateInvitation = dateInvitation; }
    public LocalDateTime getDateReponse() { return dateReponse; }
    public void setDateReponse(LocalDateTime dateReponse) { this.dateReponse = dateReponse; }
    public Long getRetirePar() { return retirePar; }
    public void setRetirePar(Long retirePar) { this.retirePar = retirePar; }
    public LocalDateTime getDateRetrait() { return dateRetrait; }
    public void setDateRetrait(LocalDateTime dateRetrait) { this.dateRetrait = dateRetrait; }
}
