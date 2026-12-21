package com.yowyob.proxymedoc.domain.model;

import java.time.LocalDateTime;

/**
 * STK-02 : un changement du stock physique, daté, signé et motivé. {@code quantite} est le delta
 * appliqué (négatif pour une sortie) ; physiqueApres = physiqueAvant + quantite.
 */
public class MouvementStock {

    public static final int MOTIF_MAX = 255;

    private Long id;
    private Long stockId;
    private Long medicamentId;
    private Long pharmacieId;
    private TypeMouvement type;
    private Integer quantite;
    private Integer physiqueAvant;
    private Integer physiqueApres;
    private String motif;
    private Long auteurId;
    private LocalDateTime dateMouvement;

    /**
     * Demande validée d'un mouvement : soit un delta, soit (inventaire) une cible. Le résultat
     * réel (avant/après) n'est connu qu'une fois appliqué en base, sous verrou.
     */
    public record Demande(TypeMouvement type, Integer delta, Integer cible, String motif) {

        public static Demande de(TypeMouvement type, Integer quantite, String motif) {
            if (type == null) {
                throw new IllegalArgumentException("Le type de mouvement est requis (ENTREE, SORTIE, AJUSTEMENT, INVENTAIRE)");
            }
            if (!type.estSaisissable()) {
                throw new IllegalArgumentException("Le type " + type + " ne peut pas être saisi");
            }
            if (quantite == null) {
                throw new IllegalArgumentException("La quantité est requise");
            }
            String m = motif == null ? "" : motif.trim();
            if (m.isEmpty()) {
                throw new IllegalArgumentException("Le motif du mouvement est requis");
            }
            if (m.length() > MOTIF_MAX) {
                throw new IllegalArgumentException("Le motif ne doit pas dépasser " + MOTIF_MAX + " caractères");
            }
            if (Math.abs((long) quantite) > 1_000_000) {
                throw new IllegalArgumentException("Quantité hors limites");
            }
            return switch (type) {
                case ENTREE -> {
                    exiger(quantite > 0, "Une entrée doit avoir une quantité > 0");
                    yield new Demande(type, quantite, null, m);
                }
                case SORTIE -> {
                    exiger(quantite > 0, "Une sortie doit avoir une quantité > 0 (elle sera retirée)");
                    yield new Demande(type, -quantite, null, m);
                }
                case AJUSTEMENT -> {
                    exiger(quantite != 0, "Un ajustement doit avoir une quantité non nulle (signée)");
                    yield new Demande(type, quantite, null, m);
                }
                case INVENTAIRE -> {
                    exiger(quantite >= 0, "Un inventaire indique la quantité comptée (≥ 0)");
                    yield new Demande(type, null, quantite, m);
                }
                case REPRISE -> throw new IllegalStateException();
            };
        }

        /** Physique résultant à partir du physique actuel. */
        public int appliquer(int physiqueAvant) {
            return cible != null ? cible : physiqueAvant + delta;
        }

        private static void exiger(boolean condition, String message) {
            if (!condition) {
                throw new IllegalArgumentException(message);
            }
        }
    }

    public static MouvementStock applique(Stock stock, Demande demande, int avant, int apres, Long auteurId) {
        MouvementStock m = new MouvementStock();
        m.stockId = stock.getId();
        m.medicamentId = stock.getMedicamentId();
        m.pharmacieId = stock.getPharmacieId();
        m.type = demande.type();
        m.quantite = apres - avant;
        m.physiqueAvant = avant;
        m.physiqueApres = apres;
        m.motif = demande.motif();
        m.auteurId = auteurId;
        m.dateMouvement = LocalDateTime.now();
        return m;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getStockId() {
        return stockId;
    }

    public void setStockId(Long stockId) {
        this.stockId = stockId;
    }

    public Long getMedicamentId() {
        return medicamentId;
    }

    public void setMedicamentId(Long medicamentId) {
        this.medicamentId = medicamentId;
    }

    public Long getPharmacieId() {
        return pharmacieId;
    }

    public void setPharmacieId(Long pharmacieId) {
        this.pharmacieId = pharmacieId;
    }

    public TypeMouvement getType() {
        return type;
    }

    public void setType(TypeMouvement type) {
        this.type = type;
    }

    public Integer getQuantite() {
        return quantite;
    }

    public void setQuantite(Integer quantite) {
        this.quantite = quantite;
    }

    public Integer getPhysiqueAvant() {
        return physiqueAvant;
    }

    public void setPhysiqueAvant(Integer physiqueAvant) {
        this.physiqueAvant = physiqueAvant;
    }

    public Integer getPhysiqueApres() {
        return physiqueApres;
    }

    public void setPhysiqueApres(Integer physiqueApres) {
        this.physiqueApres = physiqueApres;
    }

    public String getMotif() {
        return motif;
    }

    public void setMotif(String motif) {
        this.motif = motif;
    }

    public Long getAuteurId() {
        return auteurId;
    }

    public void setAuteurId(Long auteurId) {
        this.auteurId = auteurId;
    }

    public LocalDateTime getDateMouvement() {
        return dateMouvement;
    }

    public void setDateMouvement(LocalDateTime dateMouvement) {
        this.dateMouvement = dateMouvement;
    }
}
