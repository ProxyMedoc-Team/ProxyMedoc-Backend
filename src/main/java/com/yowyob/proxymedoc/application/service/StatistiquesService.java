package com.yowyob.proxymedoc.application.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.StatistiquesUseCase;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.RechercheRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReservationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StatistiquesRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StatistiquesRepositoryPort.RechercheBrute;
import com.yowyob.proxymedoc.application.port.out.UtilisateurRepositoryPort;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.service.SeuilAnonymat;
import com.yowyob.proxymedoc.domain.service.Texte;
import reactor.core.publisher.Mono;

/**
 * ADM-01 : chiffres agrégés et anonymes. Tout compteur de 1 à 4 est masqué ({@code null}) et son
 * nom listé dans {@code masques} ; un terme recherché n'apparaît que si au moins
 * {@value SeuilAnonymat#SEUIL} comptes différents l'ont cherché (les visiteurs anonymes ne comptent
 * pas : on ne sait pas combien de personnes ils sont).
 */
@Service
public class StatistiquesService implements StatistiquesUseCase {

    static final int JOURS = 30;
    static final int TOP = 10;

    private final UtilisateurRepositoryPort utilisateurs;
    private final PharmacieRepositoryPort pharmacies;
    private final ReservationRepositoryPort reservations;
    private final RechercheRepositoryPort recherches;
    private final StatistiquesRepositoryPort statistiques;

    public StatistiquesService(UtilisateurRepositoryPort utilisateurs, PharmacieRepositoryPort pharmacies,
                               ReservationRepositoryPort reservations, RechercheRepositoryPort recherches,
                               StatistiquesRepositoryPort statistiques) {
        this.utilisateurs = utilisateurs;
        this.pharmacies = pharmacies;
        this.reservations = reservations;
        this.recherches = recherches;
        this.statistiques = statistiques;
    }

    /** « patients », « pharmacies » et « searches30d » sont lus par la page admin du frontend. */
    @Override
    public Mono<Map<String, Object>> statistiques() {
        Mono<Map<String, Long>> parStatut = Mono.zip(
                        pharmacies.count(),
                        pharmacies.countByStatut(StatutPharmacie.EN_ATTENTE),
                        pharmacies.countByStatut(StatutPharmacie.VALIDEE),
                        pharmacies.countByStatut(StatutPharmacie.SUSPENDUE),
                        pharmacies.countByStatut(StatutPharmacie.REJETEE))
                .map(t -> {
                    Map<String, Long> m = new LinkedHashMap<>();
                    m.put("total", t.getT1());
                    m.put("enAttente", t.getT2());
                    m.put("validees", t.getT3());
                    m.put("suspendues", t.getT4());
                    m.put("rejetees", t.getT5());
                    return m;
                });
        LocalDateTime depuis = LocalDateTime.now().minusDays(JOURS);
        Mono<Map<String, Object>> base = Mono.zip(
                        utilisateurs.countByRole(Role.PATIENT),
                        utilisateurs.countByRole(Role.PHARMACIE),
                        utilisateurs.countByRole(Role.MEDECIN),
                        parStatut,
                        recherches.countByDateRechercheAfter(depuis),
                        reservations.countByDateReservationAfter(LocalDate.now().minusDays(JOURS)))
                .map(t -> {
                    Map<String, Object> brut = new LinkedHashMap<>();
                    brut.put("patients", t.getT1());
                    brut.put("pharmaciens", t.getT2());
                    brut.put("medecins", t.getT3());
                    brut.put("pharmacies", t.getT4());
                    brut.put("searches30d", t.getT5());
                    brut.put("reservations30d", t.getT6());
                    return brut;
                });
        return Mono.zip(base,
                        statistiques.prescriptionsParStatut(),
                        statistiques.ordonnancesPapierParStatut(),
                        statistiques.reservationsParStatut(),
                        statistiques.recherchesDepuis(depuis).collectList())
                .map(t -> {
                    Map<String, Object> brut = t.getT1();
                    brut.put("ordonnances", t.getT2());
                    brut.put("ordonnancesPapier", t.getT3());
                    brut.put("reservations", t.getT4());
                    List<String> masques = new java.util.ArrayList<>();
                    Map<String, Object> stats = anonymiser(brut, "", masques);
                    stats.put("plusRecherches30j", plusRecherches(t.getT5()));
                    stats.put("seuilAnonymat", SeuilAnonymat.SEUIL);
                    stats.put("masques", masques);
                    return stats;
                });
    }

    /** Applique le seuil à chaque compteur, y compris dans les sous-tableaux (par statut). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> anonymiser(Map<String, ?> brut, String prefixe, List<String> masques) {
        Map<String, Object> sortie = new LinkedHashMap<>();
        brut.forEach((cle, valeur) -> {
            String nom = prefixe + cle;
            if (valeur instanceof Map<?, ?> sous) {
                sortie.put(cle, anonymiser((Map<String, ?>) sous, nom + ".", masques));
            } else if (valeur instanceof Number n) {
                Long v = SeuilAnonymat.masquer(n.longValue());
                if (v == null) {
                    masques.add(nom);
                }
                sortie.put(cle, v);
            } else {
                sortie.put(cle, valeur);
            }
        });
        return sortie;
    }

    /** Termes normalisés (sans accents ni casse), cherchés par au moins 5 comptes différents. */
    static List<Map<String, Object>> plusRecherches(List<RechercheBrute> liste) {
        Map<String, Set<Long>> personnes = new HashMap<>();
        Map<String, Long> volumes = new HashMap<>();
        for (RechercheBrute r : liste) {
            String terme = Texte.normaliser(r.terme());
            if (terme.isEmpty()) {
                continue;
            }
            volumes.merge(terme, 1L, Long::sum);
            if (r.utilisateurId() != null) {
                personnes.computeIfAbsent(terme, k -> new HashSet<>()).add(r.utilisateurId());
            }
        }
        return personnes.entrySet().stream()
                .filter(e -> e.getValue().size() >= SeuilAnonymat.SEUIL)
                .sorted(Comparator.<Map.Entry<String, Set<Long>>>comparingInt(e -> e.getValue().size()).reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(TOP)
                .<Map<String, Object>>map(e -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("terme", e.getKey());
                    m.put("personnes", (long) e.getValue().size());
                    m.put("recherches", volumes.get(e.getKey()));
                    return m;
                })
                .toList();
    }
}
