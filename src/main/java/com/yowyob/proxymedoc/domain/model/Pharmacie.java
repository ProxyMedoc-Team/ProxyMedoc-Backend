package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Pharmacie. Dans le Kernel, une pharmacie est une ORGANIZATION ({@code organisationId}) ;
 * les données propres à ProxyMédoc (adresse détaillée, position, horaires, garde, statut de
 * validation...) restent ici.
 */
public class Pharmacie {

    private Long id;
    /** Organisation correspondante dans le Kernel (null tant qu'elle n'est pas créée). */
    private UUID organisationId;
    private String nom;
    /** Adresse libre affichée. */
    private String adresse;
    /** Numéro et rue (pour les itinéraires et Google Maps). */
    private String rue;
    private String quartier;
    private String ville;
    /** Repère connu à proximité (« face au marché Mokolo »), très utilisé au Cameroun. */
    private String pointRepere;
    private Double latitude;
    private Double longitude;
    private String telephone;
    private StatutPharmacie statut;
    private String horaires;
    private Boolean estDeGarde;
    private String numeroLicence;
    private String photo1Url;
    private String photo2Url;
    private String photo3Url;
    private String fichierRc;
    private String agrementMinsante;
    private Integer scoreIa;
    private String contact;
    private LocalDateTime dateCreation;
    /** PHA-02 : dernière décision d'agrément (motif d'un rejet ou d'une suspension, date, administrateur). */
    private String motifStatut;
    private LocalDateTime statutMajLe;
    private Long statutMajPar;
    /** PHA-01 : compte qui a demandé l'ouverture ; il devient titulaire quand l'officine est validée. */
    private Long demandeurId;

    /** Seules les pharmacies validées sont publiques ; l'admin voit tout, un pharmacien voit la sienne. */
    public boolean estVisiblePar(Utilisateur viewer) {
        if (statut == StatutPharmacie.VALIDEE) {
            return true;
        }
        return viewer != null && (viewer.estAdmin() || viewer.gere(id));
    }

    public boolean estValidee() {
        return statut == StatutPharmacie.VALIDEE;
    }

    /**
     * Adresse lisible « 12 rue de Nachtigal, Mokolo, Yaoundé[, Cameroun] » construite à partir des
     * champs détaillés, ou l'adresse libre si la pharmacie ne les a pas encore renseignés.
     */
    public String adresseComplete(boolean avecPays) {
        String detail = Stream.of(rue, quartier, ville)
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(", "));
        String base = detail.isEmpty() ? (adresse == null ? "" : adresse.trim()) : detail;
        if (base.isEmpty()) {
            return null;
        }
        return avecPays && !base.toLowerCase(Locale.ROOT).contains("cameroun") ? base + ", Cameroun" : base;
    }

    public List<String> images() {
        return Stream.of(photo1Url, photo2Url, photo3Url)
                .filter(url -> url != null && !url.isBlank())
                .toList();
    }

    /**
     * Applique les informations saisies par le pharmacien. null = inchangé ; texte vide = effacé
     * (sauf le nom, obligatoire).
     */
    public void appliquer(InfosPharmacie infos) {
        if ((infos.latitude() == null) != (infos.longitude() == null)) {
            throw new IllegalArgumentException("Latitude et longitude doivent être fournies ensemble");
        }
        if (infos.latitude() != null) {
            com.yowyob.proxymedoc.domain.service.Geo.exigerCameroun(infos.latitude(), infos.longitude(), "La pharmacie");
        }
        if (infos.nom() != null && infos.nom().isBlank()) {
            throw new IllegalArgumentException("Le nom de la pharmacie est requis");
        }
        if (infos.nom() != null) nom = infos.nom().trim();
        if (infos.rue() != null) rue = nettoyer(infos.rue());
        if (infos.quartier() != null) quartier = nettoyer(infos.quartier());
        if (infos.ville() != null) ville = nettoyer(infos.ville());
        if (infos.pointRepere() != null) pointRepere = nettoyer(infos.pointRepere());
        if (infos.adresse() != null) adresse = nettoyer(infos.adresse());
        if (infos.telephone() != null) telephone = nettoyer(infos.telephone());
        if (infos.contact() != null) contact = nettoyer(infos.contact());
        if (infos.numeroLicence() != null) numeroLicence = nettoyer(infos.numeroLicence());
        if (infos.horaires() != null) horaires = nettoyer(infos.horaires());
        if (infos.latitude() != null) latitude = infos.latitude();
        if (infos.longitude() != null) longitude = infos.longitude();
        if (infos.estDeGarde() != null) estDeGarde = infos.estDeGarde();
        // Adresse libre vide mais détails renseignés : on la reconstruit (affichée dans les listes).
        if (adresse == null) {
            adresse = adresseComplete(false);
        }
    }

    static String nettoyer(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public UUID getOrganisationId() {
        return organisationId;
    }

    public void setOrganisationId(UUID organisationId) {
        this.organisationId = organisationId;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public String getAdresse() {
        return adresse;
    }

    public void setAdresse(String adresse) {
        this.adresse = adresse;
    }

    public String getRue() {
        return rue;
    }

    public void setRue(String rue) {
        this.rue = rue;
    }

    public String getQuartier() {
        return quartier;
    }

    public void setQuartier(String quartier) {
        this.quartier = quartier;
    }

    public String getVille() {
        return ville;
    }

    public void setVille(String ville) {
        this.ville = ville;
    }

    public String getPointRepere() {
        return pointRepere;
    }

    public void setPointRepere(String pointRepere) {
        this.pointRepere = pointRepere;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public String getTelephone() {
        return telephone;
    }

    public void setTelephone(String telephone) {
        this.telephone = telephone;
    }

    public StatutPharmacie getStatut() {
        return statut;
    }

    public void setStatut(StatutPharmacie statut) {
        this.statut = statut;
    }

    public String getHoraires() {
        return horaires;
    }

    public void setHoraires(String horaires) {
        this.horaires = horaires;
    }

    public Boolean getEstDeGarde() {
        return estDeGarde;
    }

    public void setEstDeGarde(Boolean estDeGarde) {
        this.estDeGarde = estDeGarde;
    }

    public String getNumeroLicence() {
        return numeroLicence;
    }

    public void setNumeroLicence(String numeroLicence) {
        this.numeroLicence = numeroLicence;
    }

    public String getPhoto1Url() {
        return photo1Url;
    }

    public void setPhoto1Url(String photo1Url) {
        this.photo1Url = photo1Url;
    }

    public String getPhoto2Url() {
        return photo2Url;
    }

    public void setPhoto2Url(String photo2Url) {
        this.photo2Url = photo2Url;
    }

    public String getPhoto3Url() {
        return photo3Url;
    }

    public void setPhoto3Url(String photo3Url) {
        this.photo3Url = photo3Url;
    }

    public String getFichierRc() {
        return fichierRc;
    }

    public void setFichierRc(String fichierRc) {
        this.fichierRc = fichierRc;
    }

    public String getAgrementMinsante() {
        return agrementMinsante;
    }

    public void setAgrementMinsante(String agrementMinsante) {
        this.agrementMinsante = agrementMinsante;
    }

    public Integer getScoreIa() {
        return scoreIa;
    }

    public void setScoreIa(Integer scoreIa) {
        this.scoreIa = scoreIa;
    }

    public String getContact() {
        return contact;
    }

    public void setContact(String contact) {
        this.contact = contact;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public void setDateCreation(LocalDateTime dateCreation) {
        this.dateCreation = dateCreation;
    }

    public String getMotifStatut() {
        return motifStatut;
    }

    public void setMotifStatut(String motifStatut) {
        this.motifStatut = motifStatut;
    }

    public LocalDateTime getStatutMajLe() {
        return statutMajLe;
    }

    public void setStatutMajLe(LocalDateTime statutMajLe) {
        this.statutMajLe = statutMajLe;
    }

    public Long getStatutMajPar() {
        return statutMajPar;
    }

    public void setStatutMajPar(Long statutMajPar) {
        this.statutMajPar = statutMajPar;
    }

    public Long getDemandeurId() {
        return demandeurId;
    }

    public void setDemandeurId(Long demandeurId) {
        this.demandeurId = demandeurId;
    }
}
