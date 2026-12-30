package com.yowyob.proxymedoc.application.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.AuditUseCase;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.JournalAuditLecturePort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.EntreeJournalAudit;
import com.yowyob.proxymedoc.domain.model.FiltreAudit;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.Role;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import com.yowyob.proxymedoc.domain.model.VerificationAudit;
import reactor.core.publisher.Mono;

/**
 * Bloc 6 : vérification de la chaîne d'empreintes (AUD-02) et historique filtré (AUD-03). Le
 * journal ne contient aucun contenu médical (identifiants, actions et statuts seulement) : il peut
 * être montré tel quel à chacun dans son périmètre. Le rôle Auditeur prévu par le cahier n'existe
 * pas encore : l'admin en tient lieu (docs/AUDIT.md).
 */
@Service
public class AuditService implements AuditUseCase {

    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9._:-]{0,59}");
    private static final Pattern IDENTIFIANT = Pattern.compile(
            "[0-9]{1,20}|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final JournalAuditLecturePort journal;

    public AuditService(JournalAuditLecturePort journal) {
        this.journal = journal;
    }

    @Override
    public Mono<VerificationAudit> verifier(Utilisateur admin) {
        return ControleAcces.exigerAdmin(admin, "vérifier le journal d'audit")
                .flatMap(a -> journal.chaine().reduce(VerificationAudit.depart(), VerificationAudit::suivante))
                .flatMap(etat -> journal.tete().map(etat::avecTete).defaultIfEmpty(etat.avecTete(null)));
    }

    @Override
    public Mono<Page<EntreeJournalAudit>> historique(Utilisateur lecteur, String acteur, String objet, LocalDate du,
                                                    LocalDate au, Pagination pagination) {
        if (lecteur == null || lecteur.getId() == null) {
            return Mono.error(new AccesRefuseException("Connexion requise pour consulter l'historique"));
        }
        FiltreAudit demande;
        try {
            demande = filtre(acteur, objet, du, au);
        } catch (IllegalArgumentException e) {
            return Mono.error(e);
        }
        FiltreAudit perimetre = perimetre(lecteur);
        // Le périmètre s'ajoute au filtre demandé (ET) : demander un autre acteur ou une autre
        // officine que les siens ne renvoie rien.
        if (contredit(demande.acteurId(), perimetre.acteurId())
                || contredit(demande.contexteId(), perimetre.contexteId())) {
            return Mono.just(new Page<>(List.of(), pagination.page(), pagination.taille(), 0));
        }
        return journal.rechercher(demande.limiteA(perimetre.acteurId(), perimetre.contexteType(), perimetre.contexteId()),
                pagination);
    }

    /** Admin : tout ; titulaire : les événements de son officine ; les autres : leurs actions. */
    static FiltreAudit perimetre(Utilisateur lecteur) {
        if (lecteur.estAdmin()) {
            return new FiltreAudit(null, null, null, null, null, null, null);
        }
        if (lecteur.getRole() == Role.PHARMACIE && lecteur.getPharmacieId() != null && lecteur.estTitulaire()) {
            return new FiltreAudit(null, null, null, "OFFICINE", lecteur.getPharmacieId().toString(), null, null);
        }
        return new FiltreAudit(lecteur.getId().toString(), null, null, null, null, null, null);
    }

    static FiltreAudit filtre(String acteur, String objet, LocalDate du, LocalDate au) {
        String acteurId = vide(acteur) ? null : identifiant(acteur.trim(), "acteur");
        String objetType = null;
        String objetId = null;
        if (!vide(objet)) {
            String[] parties = objet.trim().split(":", 2);
            objetType = parties[0].toUpperCase(Locale.ROOT);
            if (!CODE.matcher(objetType).matches()) {
                throw new IllegalArgumentException("objet doit être un type (ex. RESERVATION) ou type:identifiant");
            }
            objetId = parties.length == 2 ? identifiant(parties[1], "objet") : null;
        }
        if (du != null && au != null && au.isBefore(du)) {
            throw new IllegalArgumentException("La date de fin (au) précède la date de début (du)");
        }
        Instant debut = du == null ? null : du.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant fin = au == null ? null : au.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return new FiltreAudit(acteurId, objetType, objetId, null, null, debut, fin);
    }

    private static String identifiant(String valeur, String champ) {
        if (!IDENTIFIANT.matcher(valeur).matches()) {
            throw new IllegalArgumentException(champ + " doit être un identifiant numérique ou UUID");
        }
        return valeur.toLowerCase(Locale.ROOT);
    }

    private static boolean contredit(String demande, String impose) {
        return demande != null && impose != null && !Objects.equals(demande, impose);
    }

    private static boolean vide(String s) {
        return s == null || s.isBlank();
    }
}
