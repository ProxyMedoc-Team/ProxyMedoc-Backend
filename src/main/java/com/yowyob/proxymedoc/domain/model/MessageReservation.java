package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;

/**
 * MSG-01 : message texte entre le patient et l'officine, rattaché à une réservation. Visible des
 * seuls participants (ni l'administrateur ni une autre officine), fermé {@value #JOURS_APRES_FIN}
 * jours après la fin de la réservation.
 */
public class MessageReservation {

    public static final int LONGUEUR_MAX = 1000;
    public static final int JOURS_APRES_FIN = 30;

    public enum Cote { PATIENT, OFFICINE }

    private Long id;
    private Long reservationId;
    private Long auteurId;
    private Cote cote;
    private String texte;
    private LocalDateTime creeLe;

    public static MessageReservation ecrire(Reservation r, Utilisateur auteur, Cote cote, String texte,
                                            LocalDateTime maintenant) {
        String t = texte == null ? "" : texte.strip();
        if (t.isEmpty()) {
            throw new IllegalArgumentException("Le message est vide");
        }
        if (t.length() > LONGUEUR_MAX) {
            throw new IllegalArgumentException("Le message dépasse " + LONGUEUR_MAX + " caractères");
        }
        if (!estOuverte(r, maintenant.toLocalDate())) {
            throw new TransitionInterditeException("La conversation de cette réservation est fermée");
        }
        MessageReservation m = new MessageReservation();
        m.reservationId = r.getId();
        m.auteurId = auteur.getId();
        m.cote = cote;
        m.texte = t;
        m.creeLe = maintenant;
        return m;
    }

    /**
     * Ouverte tant que la réservation est en cours, puis {@value #JOURS_APRES_FIN} jours.
     *
     * <p><b>Provisoire</b> : la réservation n'a pas encore de date de clôture (modèle refait par le
     * lot D). La fin est approchée par la date limite de retrait, toujours postérieure ou égale à
     * la fin réelle : la conversation peut donc rester ouverte un peu plus de 30 jours après un
     * refus ou une annulation anticipés, jamais moins. À remplacer par la date de clôture.
     */
    public static boolean estOuverte(Reservation r, LocalDate aujourdHui) {
        if (r.getStatut() == null || Reservation.ACTIVES.contains(r.getStatut())) {
            return true;
        }
        LocalDate fin = r.getDateExpiration();
        return fin == null || !aujourdHui.isAfter(fin.plusDays(JOURS_APRES_FIN));
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getReservationId() { return reservationId; }
    public void setReservationId(Long reservationId) { this.reservationId = reservationId; }
    public Long getAuteurId() { return auteurId; }
    public void setAuteurId(Long auteurId) { this.auteurId = auteurId; }
    public Cote getCote() { return cote; }
    public void setCote(Cote cote) { this.cote = cote; }
    public String getTexte() { return texte; }
    public void setTexte(String texte) { this.texte = texte; }
    public LocalDateTime getCreeLe() { return creeLe; }
    public void setCreeLe(LocalDateTime creeLe) { this.creeLe = creeLe; }
}
