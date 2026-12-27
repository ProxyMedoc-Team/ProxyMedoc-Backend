package com.yowyob.proxymedoc.adapter.in.web;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.codec.multipart.Part;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import com.yowyob.proxymedoc.adapter.in.web.security.ConvertisseurJetons;
import com.yowyob.proxymedoc.adapter.in.web.security.SessionUtilisateur;
import com.yowyob.proxymedoc.adapter.in.web.security.UtilisateurCourant;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.DemandeInscription;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.Identite;
import com.yowyob.proxymedoc.application.port.in.ProfilsUseCase.ProfilCree;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Canal;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.Jetons;
import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort.NouveauCompte;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Connexion et inscription. Les comptes (email, mot de passe) sont gérés par le Kernel AUTH : ces
 * endpoints relaient les appels avec la clé de l'application, puis rattachent le compte à son
 * profil ProxyMédoc. Les réponses gardent la forme de l'ancien backend (token, type, user).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final int LONGUEUR_MIN_MOT_DE_PASSE = 8;

    private final IdentiteKernelPort identite;
    private final ProfilsUseCase profils;
    private final ReactiveJwtDecoder decodeur;
    private final UtilisateurCourant courant;
    private final ConvertisseurJetons convertisseur;
    private final LimiteurRenvoiVerification limiteur;

    public AuthController(IdentiteKernelPort identite, ProfilsUseCase profils, ReactiveJwtDecoder decodeur,
                          UtilisateurCourant courant, ConvertisseurJetons convertisseur,
                          LimiteurRenvoiVerification limiteur) {
        this.identite = identite;
        this.profils = profils;
        this.decodeur = decodeur;
        this.courant = courant;
        this.convertisseur = convertisseur;
        this.limiteur = limiteur;
    }

    /** {"email", "password"} → jeton Kernel + profil ProxyMédoc (null s'il reste à créer). */
    @PostMapping("/login")
    public Mono<Map<String, Object>> connexion(@RequestBody Map<String, Object> corps) {
        String email = texte(corps, "email").toLowerCase(Locale.ROOT);
        String motDePasse = texte(corps, "password");
        if (email.isEmpty() || motDePasse.isEmpty()) {
            return Mono.error(new IllegalArgumentException("Email ou mot de passe manquant"));
        }
        return identite.connexion(email, motDePasse)
                .flatMap(jetons -> decodeur.decode(jetons.accessToken())
                        .flatMap(convertisseur::resoudre)
                        .doOnNext(resolu -> rattraperOrganisations(resolu.utilisateur(), jetons.accessToken()))
                        .map(resolu -> reponse("Connexion réussie", jetons, resolu.utilisateur(), null)));
    }

    /**
     * Rattrapage des organisations Yowyob manquantes des officines du compte, avec SON jeton (le
     * Kernel rattache l'organisation à l'acteur du jeton). En arrière-plan : la connexion n'attend
     * pas les appels au Kernel et n'échoue jamais à cause d'eux (les échecs sont journalisés).
     */
    private void rattraperOrganisations(Utilisateur utilisateur, String jeton) {
        if (utilisateur != null) {
            profils.rattraperOrganisations(utilisateur, jeton).subscribe();
        }
    }

    /**
     * IDN-02 : {"refreshToken"} → nouveaux jetons (le jeton de rafraîchissement peut changer : garder
     * celui de la réponse) et profil. 401 si le jeton est inconnu, expiré ou révoqué.
     */
    @PostMapping("/refresh")
    public Mono<Map<String, Object>> rafraichir(@RequestBody Map<String, Object> corps) {
        String jeton = texte(corps, "refreshToken");
        if (jeton.isEmpty()) {
            return Mono.error(new IllegalArgumentException("Le jeton de rafraîchissement est requis"));
        }
        return identite.rafraichir(jeton)
                .flatMap(jetons -> decodeur.decode(jetons.accessToken())
                        .flatMap(convertisseur::resoudre)
                        .map(resolu -> reponse("Session renouvelée", jetons, resolu.utilisateur(), null)));
    }

    /**
     * IDN-02 : {"refreshToken"} révoqué auprès du service d'identité. Réussit toujours, même si le
     * jeton est déjà invalide ; le jeton d'accès (« Authorization », facultatif) expire de lui-même.
     */
    @PostMapping("/logout")
    public Mono<Map<String, Object>> deconnexion(@RequestBody(required = false) Map<String, Object> corps,
                                                  @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation) {
        String acces = autorisation != null && autorisation.regionMatches(true, 0, "Bearer ", 0, 7)
                ? autorisation.substring(7).trim() : null;
        return identite.deconnexion(acces, corps == null ? null : texte(corps, "refreshToken"))
                .thenReturn(Map.<String, Object>of("success", true, "message", "Déconnexion réussie"));
    }

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Map<String, Object>> inscriptionJson(@RequestBody Map<String, Object> corps) {
        Map<String, String> champs = new HashMap<>();
        corps.forEach((k, v) -> champs.put(k, v == null ? null : String.valueOf(v)));
        return inscrire(champs, Multipart.AUCUN, Multipart.AUCUN, List.of());
    }

    /** Inscription avec documents : agrementMinsante, fichierRc, pharmacyImages (3 max). */
    @PostMapping(value = "/register", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<Map<String, Object>> inscriptionMultipart(ServerWebExchange exchange) {
        return exchange.getMultipartData().flatMap(parts -> Mono.zip(
                        Multipart.fichier(parts, "agrementMinsante"),
                        Multipart.fichier(parts, "fichierRc"),
                        Multipart.fichiers(parts, "pharmacyImages"))
                .flatMap(f -> inscrire(champs(parts), f.getT1(), f.getT2(), f.getT3())));
    }

    /**
     * Si la requête porte déjà un jeton Kernel valide (compte créé ailleurs, sans profil), on crée
     * seulement le profil ; sinon on crée d'abord le compte dans le Kernel. La validation utilise
     * l'email du jeton quand il existe : le champ n'est donc requis que pour une vraie inscription.
     */
    private Mono<Map<String, Object>> inscrire(Map<String, String> c, FichierEnvoye agrement, FichierEnvoye rc,
                                               List<FichierEnvoye> photos) {
        DemandeInscription demande = demande(c, agrement, rc, photos);
        return courant.session().map(Optional::of).defaultIfEmpty(Optional.empty())
                .flatMap(session -> profils.verifier(demande,
                                session.map(SessionUtilisateur::email).orElse(demande.email()))
                        .thenReturn(session))
                .flatMap(session -> session.isPresent()
                        ? Mono.just(new Compte(new Identite(session.get().subject(), session.get().email()),
                                new Jetons(session.get().jeton(), null)))
                        : creerCompteKernel(c, demande))
                .flatMap(compte -> profils.inscrire(demande, compte.identite(), compte.jetons().accessToken())
                        .map(cree -> reponse("Inscription réussie", compte.jetons(), cree.utilisateur(), cree)));
    }

    private record Compte(Identite identite, Jetons jetons) {
    }

    private Mono<Compte> creerCompteKernel(Map<String, String> c, DemandeInscription d) {
        String motDePasse = c.getOrDefault("password", "");
        if (motDePasse == null || motDePasse.length() < LONGUEUR_MIN_MOT_DE_PASSE) {
            return Mono.error(new IllegalArgumentException(
                    "Le mot de passe doit contenir au moins " + LONGUEUR_MIN_MOT_DE_PASSE + " caractères"));
        }
        return identite.inscription(new NouveauCompte(d.prenom(), d.nom(), d.email(), d.telephone(), motDePasse))
                .flatMap(jetons -> decodeur.decode(jetons.accessToken())
                        .flatMap(jwt -> convertisseur.completer(ConvertisseurJetons.identite(jwt), jetons.accessToken()))
                        .map(id -> new Compte(id, jetons)));
    }

    /**
     * Profil de l'utilisateur connecté ; « profilRequis » si l'inscription reste à terminer. Un
     * compte anonymisé (CNF-02) reçoit 403 : il n'a plus de profil à montrer ni à recréer.
     */
    @GetMapping("/me")
    public Mono<Map<String, Object>> moi() {
        return courant.session()
                .switchIfEmpty(Mono.error(new AccesRefuseException("Non authentifié")))
                .flatMap(s -> s.utilisateur() != null && s.utilisateur().estAnonymise()
                        ? courant.requis().thenReturn(s)
                        : Mono.just(s))
                .map(AuthController::moi);
    }

    private static Map<String, Object> moi(SessionUtilisateur s) {
        Map<String, Object> m = new HashMap<>();
        m.put("success", true);
        m.put("user", s.utilisateur() == null ? null : Payloads.utilisateur(s.utilisateur()));
        m.put("profilRequis", s.utilisateur() == null);
        m.put("email", s.email());
        return m;
    }

    // ------------------------------------------------------------------ IDN-01 : vérification du contact

    /**
     * IDN-01 : (re)envoie la vérification. {"canal": "email", "email"} : le service d'identité renvoie
     * le lien de vérification. {"canal": "telephone", "telephone"} : un code OTP part par SMS ; la
     * réponse contient le {@code defi} à renvoyer avec le code à {@code /api/auth/verify}.
     * Route publique, donc limitée (coût des SMS) : 429 TROP_DE_DEMANDES avec l'en-tête Retry-After
     * au-delà des seuils de {@link LimiteurRenvoiVerification}.
     */
    @PostMapping("/verify/renvoyer")
    public Mono<Map<String, Object>> renvoyerVerification(@RequestBody Map<String, Object> corps,
                                                          @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation,
                                                          ServerWebExchange echange) {
        Canal canal = canal(corps);
        String destinataire = texte(corps, canal == Canal.EMAIL ? "email" : "telephone");
        String ip = limiteur.ipCliente(echange.getRequest());
        // Limite vérifiée AVANT l'appel au Kernel : un envoi refusé ne coûte aucun SMS.
        return courant.session().map(SessionUtilisateur::subject).defaultIfEmpty("")
                .doOnNext(compte -> limiteur.autoriser(canal,
                        destinataire.isBlank() && !compte.isEmpty() ? "compte:" + compte : destinataire,
                        ip, compte.isEmpty() ? null : compte))
                .then(Mono.defer(() -> identite.envoyerVerification(canal, destinataire, jetonPorteur(autorisation))))
                .map(v -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("success", true);
                    m.put("canal", v.canal() == Canal.EMAIL ? "email" : "telephone");
                    m.put("message", v.canal() == Canal.EMAIL ? "Lien de vérification envoyé par email"
                            : "Code de vérification envoyé par SMS");
                    m.put("defi", v.defi());
                    m.put("expireDansSecondes", v.expireDansSecondes());
                    if (v.codeDev() != null) {
                        m.put("codeDev", v.codeDev());
                    }
                    return m;
                });
    }

    /**
     * IDN-01 : confirme le contact. {"canal": "email", "token"} (jeton du lien reçu) ou
     * {"canal": "telephone", "defi", "code"}. 400 si la preuve est invalide ou expirée.
     */
    @PostMapping("/verify")
    public Mono<Map<String, Object>> verifier(@RequestBody Map<String, Object> corps,
                                              @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String autorisation) {
        Canal canal = canal(corps);
        String preuve = texte(corps, canal == Canal.EMAIL ? "token" : "defi");
        return identite.confirmerVerification(canal, preuve, texte(corps, "code"), jetonPorteur(autorisation))
                .thenReturn(Map.<String, Object>of("success", true, "canal", canal == Canal.EMAIL ? "email" : "telephone",
                        "message", canal == Canal.EMAIL ? "Email vérifié" : "Téléphone vérifié"));
    }

    private static Canal canal(Map<String, Object> corps) {
        return switch (texte(corps, "canal").toLowerCase(Locale.ROOT)) {
            case "email", "e-mail", "mail" -> Canal.EMAIL;
            case "telephone", "téléphone", "sms", "phone" -> Canal.TELEPHONE;
            default -> throw new IllegalArgumentException("Canal requis : « email » ou « telephone »");
        };
    }

    private static String jetonPorteur(String autorisation) {
        return autorisation != null && autorisation.regionMatches(true, 0, "Bearer ", 0, 7)
                ? autorisation.substring(7).trim() : null;
    }

    private static Map<String, Object> reponse(String message, Jetons jetons, Utilisateur u, ProfilCree cree) {
        Map<String, Object> m = new HashMap<>();
        m.put("success", true);
        m.put("message", message);
        m.put("token", jetons.accessToken());
        m.put("refreshToken", jetons.refreshToken());
        m.put("type", "Bearer");
        m.put("user", u == null ? null : Payloads.utilisateur(u));
        m.put("profilRequis", u == null);
        if (cree != null && cree.pharmacie() != null) {
            Map<String, Object> pharmacie = new HashMap<>();
            pharmacie.put("id", cree.pharmacie().getId());
            pharmacie.put("photo1Url", cree.pharmacie().getPhoto1Url());
            pharmacie.put("photo2Url", cree.pharmacie().getPhoto2Url());
            pharmacie.put("photo3Url", cree.pharmacie().getPhoto3Url());
            m.put("pharmacy", pharmacie);
        }
        return m;
    }

    /** Champs du formulaire d'inscription (aussi utilisé par la demande d'officine, PHA-01). */
    static DemandeInscription demande(Map<String, String> c, FichierEnvoye agrement, FichierEnvoye rc,
                                              List<FichierEnvoye> photos) {
        String nom = c.getOrDefault("nom", c.get("name"));
        String telephone = c.get("phone");
        return new DemandeInscription(
                c.getOrDefault("role", "patient"), nom, c.get("prenom"),
                c.getOrDefault("email", "").trim().toLowerCase(Locale.ROOT), telephone,
                c.get("pharmacyName"), c.get("pharmacyPhone"), c.get("licence"),
                c.get("adresse"), c.get("rue"), c.get("quartier"), c.get("ville"), c.get("pointRepere"),
                nombre(c.get("latitude")), nombre(c.get("longitude")), c.get("horaires"),
                Boolean.parseBoolean(c.getOrDefault("estDeGarde", "false")), c.get("contact"),
                agrement, rc, photos);
    }

    static Map<String, String> champs(MultiValueMap<String, Part> parts) {
        Map<String, String> champs = new HashMap<>();
        parts.keySet().forEach(cle -> {
            String v = Multipart.texte(parts, cle);
            if (v != null) champs.put(cle, v);
        });
        return champs;
    }

    private static String texte(Map<String, Object> corps, String cle) {
        Object v = corps.get(cle);
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static Double nombre(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
