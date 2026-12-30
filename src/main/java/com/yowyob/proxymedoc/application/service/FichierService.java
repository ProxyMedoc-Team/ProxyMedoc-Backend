package com.yowyob.proxymedoc.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.FichiersUseCase;
import com.yowyob.proxymedoc.application.port.out.HabilitationRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.OrdonnanceRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort.FichierStocke;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.Habilitation;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/** TEC-03 : liens de téléchargement à durée limitée, émis après contrôle d'accès et audités. */
@Service
public class FichierService implements FichiersUseCase {

    public static final String ROUTE_TELECHARGEMENT = "/api/fichiers/telecharger?jeton=";
    private static final Pattern ORDONNANCE = Pattern.compile("ordonnance-([0-9]{1,18})");
    private static final Pattern HABILITATION = Pattern.compile("habilitation-([0-9]{1,18})-([1-9])");
    private static final Pattern PHARMACIE = Pattern.compile("pharmacie-([0-9]{1,18})-(agrement|rc)");

    private final OrdonnanceRepositoryPort ordonnances;
    private final HabilitationRepositoryPort habilitations;
    private final PharmacieRepositoryPort pharmacies;
    private final StockageFichiersPort fichiers;
    private final AuditMetier audit;
    private final SignatureLiens signature;
    private final Duration duree;
    private final Clock horloge;

    @Autowired
    public FichierService(OrdonnanceRepositoryPort ordonnances, HabilitationRepositoryPort habilitations,
                          PharmacieRepositoryPort pharmacies, StockageFichiersPort fichiers, AuditMetier audit,
                          @Value("${app.fichiers.secret-liens:}") String secret,
                          @Value("${app.fichiers.duree-lien:PT5M}") Duration duree) {
        this(ordonnances, habilitations, pharmacies, fichiers, audit, new SignatureLiens(secret, Clock.systemUTC()),
                duree, Clock.systemUTC());
    }

    FichierService(OrdonnanceRepositoryPort ordonnances, HabilitationRepositoryPort habilitations,
                   PharmacieRepositoryPort pharmacies, StockageFichiersPort fichiers, AuditMetier audit,
                   SignatureLiens signature, Duration duree, Clock horloge) {
        this.ordonnances = ordonnances;
        this.habilitations = habilitations;
        this.pharmacies = pharmacies;
        this.fichiers = fichiers;
        this.audit = audit;
        this.signature = signature;
        this.duree = duree;
        this.horloge = horloge;
    }

    /** Fichier autorisé : sa référence de stockage et l'objet métier qui le porte (pour l'audit). */
    record Cible(String reference, String objetType, Long objetId) {
    }

    @Override
    public Mono<LienFichier> lien(Utilisateur demandeur, String id) {
        if (demandeur == null || demandeur.getId() == null) {
            return Mono.error(new AccesRefuseException("Connexion requise pour télécharger un fichier"));
        }
        return cible(demandeur, id == null ? "" : id)
                .filter(c -> c.reference() != null && !c.reference().isBlank())
                .switchIfEmpty(Mono.error(new IntrouvableException("Fichier introuvable")))
                .flatMap(c -> {
                    Instant expiration = horloge.instant().plus(duree);
                    return audit.enregistrer(demandeur, c.objetType(), c.objetId(), "FICHIER_LIEN_EMIS", null, null)
                            .thenReturn(new LienFichier(ROUTE_TELECHARGEMENT + signature.signer(c.reference(), expiration),
                                    expiration));
                });
    }

    @Override
    public Mono<FichierStocke> telecharger(String jeton) {
        return Mono.justOrEmpty(signature.verifier(jeton))
                .flatMap(fichiers::lire)
                .switchIfEmpty(Mono.error(new IntrouvableException("Lien invalide ou expiré")));
    }

    private Mono<Cible> cible(Utilisateur u, String id) {
        Matcher m = ORDONNANCE.matcher(id);
        if (m.matches()) {
            return ControleAcces.exigerAcces(ordonnances.findById(Long.parseLong(m.group(1))), u,
                            (lecteur, o) -> o.estVisiblePar(lecteur), "télécharger une ordonnance", "Fichier")
                    .map(o -> new Cible(o.getFichierUrl(), "ORDONNANCE_PAPIER", o.getId()));
        }
        m = HABILITATION.matcher(id);
        if (m.matches()) {
            int numero = Integer.parseInt(m.group(2));
            return ControleAcces.exigerAcces(habilitations.findById(Long.parseLong(m.group(1))), u,
                            (lecteur, h) -> lecteur.estAdmin() || Objects.equals(h.getUtilisateurId(), lecteur.getId()),
                            "télécharger une pièce d'habilitation", "Fichier")
                    .flatMap(h -> piece(h, numero));
        }
        m = PHARMACIE.matcher(id);
        if (m.matches()) {
            boolean agrement = m.group(2).equals("agrement");
            return ControleAcces.exigerAcces(pharmacies.findById(Long.parseLong(m.group(1))), u,
                            FichierService::peutLireDocuments, "télécharger un document d'officine", "Fichier")
                    .map(p -> new Cible(agrement ? p.getAgrementMinsante() : p.getFichierRc(), "PHARMACIE", p.getId()));
        }
        return Mono.error(new IntrouvableException("Fichier introuvable"));
    }

    private static Mono<Cible> piece(Habilitation h, int numero) {
        List<String> refs = h.references();
        return numero > refs.size() ? Mono.empty() : Mono.just(new Cible(refs.get(numero - 1), "HABILITATION", h.getId()));
    }

    /** Documents d'agrément : l'admin, le demandeur, ou le titulaire de l'officine. */
    static boolean peutLireDocuments(Utilisateur u, Pharmacie p) {
        return u.estAdmin() || Objects.equals(p.getDemandeurId(), u.getId()) || (u.gere(p.getId()) && u.estTitulaire());
    }
}
