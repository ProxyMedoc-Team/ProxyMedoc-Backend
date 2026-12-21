package com.yowyob.proxymedoc.domain.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;

/**
 * Recherche patient « où trouver ce médicament ? » : parmi les offres en stock, garde celles dont
 * la dénomination correspond, puis les classe d'abord par dosage correspondant, ensuite par un score
 * multicritère (50 % distance, 50 % prix, normalisés entre 0 et 1 ; plus bas = mieux).
 */
public final class ClassementOffres {

    private static final Pattern NOMBRE = Pattern.compile("\\d+");
    private static final double POIDS_DISTANCE = 0.5;
    private static final double POIDS_PRIX = 0.5;

    private ClassementOffres() {
    }

    /** REC-02 : ordre des résultats. COMBINE = score 50 % distance / 50 % prix. */
    public enum Tri {
        DISTANCE, PRIX, COMBINE;

        public static Tri de(String valeur, boolean avecPosition) {
            if (valeur == null || valeur.isBlank()) {
                return avecPosition ? COMBINE : PRIX;
            }
            Tri tri;
            try {
                tri = valueOf(valeur.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("tri doit valoir distance, prix ou combine");
            }
            if (tri != PRIX && !avecPosition) {
                throw new IllegalArgumentException("Le tri par " + tri.name().toLowerCase(java.util.Locale.ROOT)
                        + " demande une position (lat, lon) au Cameroun");
            }
            return tri;
        }
    }

    /** Un médicament en stock dans une pharmacie. */
    public record Offre(Stock stock, Medicament medicament, Pharmacie pharmacie) {
    }

    /** Offre retenue, avec sa distance, son score et le critère de dosage. */
    public record OffreClassee(Offre offre, double distance, String distanceSource, boolean dosageMatch,
                               int prix, double score) {
    }

    /** Offres dont la dénomination correspond à la requête (et géolocalisées si on a une position). */
    public static List<Offre> filtrer(List<Offre> offres, String q, boolean avecPosition) {
        String requete = Texte.normaliser(q);
        List<String> mots = Arrays.stream(requete.split("\\s+")).filter(t -> !t.isBlank()).toList();
        return offres.stream()
                .filter(o -> o.medicament().getDenomination() != null)
                .filter(o -> correspond(o.medicament().getDenomination(), requete, mots))
                .filter(o -> !avecPosition || (o.pharmacie().getLatitude() != null && o.pharmacie().getLongitude() != null))
                .toList();
    }

    /**
     * Classe les offres. {@code routes} : distances par la route (km) par id de pharmacie, quand le
     * service d'itinéraire a répondu ; à défaut, distance à vol d'oiseau.
     */
    public static List<OffreClassee> classer(List<Offre> offres, String q, Double lat, Double lon, Map<Long, Double> routes) {
        List<String> nombres = nombres(Texte.normaliser(q));
        List<OffreClassee> provisoires = new ArrayList<>();
        for (Offre o : offres) {
            double distance = 0.0;
            String source = "none";
            if (lat != null && lon != null) {
                Double route = routes.get(o.pharmacie().getId());
                if (route != null) {
                    distance = route;
                    source = "ors";
                } else {
                    distance = Geo.distanceKm(o.pharmacie().getLatitude(), o.pharmacie().getLongitude(), lat, lon);
                    source = "haversine";
                }
            }
            int prix = o.stock().getPrixUnitaire() != null ? o.stock().getPrixUnitaire() : 0;
            provisoires.add(new OffreClassee(o, distance, source, dosageCorrespond(o.medicament(), nombres), prix, 0));
        }
        double minD = provisoires.stream().mapToDouble(OffreClassee::distance).min().orElse(0);
        double maxD = provisoires.stream().mapToDouble(OffreClassee::distance).max().orElse(0);
        double minP = provisoires.stream().mapToInt(OffreClassee::prix).min().orElse(0);
        double maxP = provisoires.stream().mapToInt(OffreClassee::prix).max().orElse(0);
        return provisoires.stream()
                .map(e -> {
                    double d = maxD > minD ? (e.distance() - minD) / (maxD - minD) : 0.0;
                    double p = maxP > minP ? (double) (e.prix() - minP) / (maxP - minP) : 0.0;
                    return new OffreClassee(e.offre(), e.distance(), e.distanceSource(), e.dosageMatch(), e.prix(),
                            POIDS_DISTANCE * d + POIDS_PRIX * p);
                })
                .sorted(comparateur(Tri.COMBINE))
                .toList();
    }

    /** REC-02 : tri stable (à égalité, toujours le même ordre : la pagination ne saute ni ne répète rien). */
    public static List<OffreClassee> trier(List<OffreClassee> offres, Tri tri) {
        return offres.stream().sorted(comparateur(tri)).toList();
    }

    static Comparator<OffreClassee> comparateur(Tri tri) {
        Comparator<OffreClassee> dosage = Comparator.comparing((OffreClassee e) -> !e.dosageMatch());
        Comparator<OffreClassee> principal = switch (tri) {
            case DISTANCE -> dosage.thenComparingDouble(OffreClassee::distance).thenComparingDouble(OffreClassee::prix);
            case PRIX -> dosage.thenComparingDouble(OffreClassee::prix).thenComparingDouble(OffreClassee::distance);
            case COMBINE -> dosage.thenComparingDouble(OffreClassee::score).thenComparingDouble(OffreClassee::distance)
                    .thenComparingDouble(OffreClassee::prix);
        };
        return principal
                .thenComparing(e -> e.offre().pharmacie().getId(), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(e -> e.offre().medicament().getId(), Comparator.nullsLast(Comparator.naturalOrder()));
    }

    static boolean correspond(String denomination, String requete, List<String> mots) {
        String nom = Texte.normaliser(denomination);
        if (nom.contains(requete) || requete.contains(nom)) {
            return true;
        }
        if (mots.stream().anyMatch(t -> t.length() >= 3 && nom.contains(t))) {
            return true;
        }
        return Arrays.stream(nom.split("\\s+")).filter(t -> t.length() >= 3).anyMatch(requete::contains);
    }

    private static boolean dosageCorrespond(Medicament m, List<String> nombres) {
        if (nombres.isEmpty() || m.getDosage() == null) {
            return false;
        }
        String dosage = Texte.normaliser(m.getDosage());
        return nombres.stream().anyMatch(dosage::contains);
    }

    private static List<String> nombres(String valeur) {
        List<String> out = new ArrayList<>();
        Matcher m = NOMBRE.matcher(valeur);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }
}
