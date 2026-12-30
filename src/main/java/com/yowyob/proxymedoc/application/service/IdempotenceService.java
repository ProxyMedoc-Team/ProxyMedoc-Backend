package com.yowyob.proxymedoc.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.IdempotenceUseCase;
import com.yowyob.proxymedoc.application.port.out.IdempotencePort;
import reactor.core.publisher.Mono;

/** AUD-04 : règles de l'en-tête Idempotency-Key (docs/AUDIT.md). */
@Service
public class IdempotenceService implements IdempotenceUseCase {

    /** Durée pendant laquelle une réponse est rejouée. */
    public static final Duration CONSERVATION = Duration.ofHours(24);
    /** Une réservation restée « en cours » plus longtemps est jugée abandonnée (arrêt du serveur). */
    public static final Duration ABANDON = Duration.ofMinutes(10);
    /** Au-delà, la réponse n'est pas mémorisée (la clé est libérée). */
    public static final int CORPS_MAX = 1024 * 1024;
    public static final Pattern CLE = Pattern.compile("[A-Za-z0-9_.:-]{1,100}");

    private final IdempotencePort memoire;
    private final Clock horloge;

    @Autowired
    public IdempotenceService(IdempotencePort memoire) {
        this(memoire, Clock.systemUTC());
    }

    IdempotenceService(IdempotencePort memoire, Clock horloge) {
        this.memoire = memoire;
        this.horloge = horloge;
    }

    public static boolean cleValide(String cle) {
        return cle != null && CLE.matcher(cle).matches();
    }

    @Override
    public Mono<Reservation> reserver(long utilisateurId, String cle, String methode, String chemin) {
        return memoire.reserver(utilisateurId, cle, methode, chemin)
                .flatMap(nouvelle -> nouvelle
                        ? Mono.<Reservation>just(new Reservation.Nouvelle())
                        : memoire.lire(utilisateurId, cle)
                                .map(r -> existante(r, methode, chemin))
                                // Purgée entre les deux lectures : on la traite comme encore occupée.
                                .defaultIfEmpty(new Reservation.EnCours()));
    }

    static Reservation existante(IdempotencePort.ReponseMemorisee r, String methode, String chemin) {
        if (!r.methode().equals(methode) || !r.chemin().equals(chemin)) {
            return new Reservation.Conflit();
        }
        return r.enCours() ? new Reservation.EnCours() : new Reservation.Rejeu(r);
    }

    @Override
    public Mono<Void> terminer(long utilisateurId, String cle, int codeHttp, String typeContenu, byte[] corps) {
        if (codeHttp >= 500 || (corps != null && corps.length > CORPS_MAX)) {
            return memoire.oublier(utilisateurId, cle);
        }
        return memoire.terminer(utilisateurId, cle, codeHttp, typeContenu, corps == null ? new byte[0] : corps);
    }

    @Override
    public Mono<Void> oublier(long utilisateurId, String cle) {
        return memoire.oublier(utilisateurId, cle);
    }

    @Override
    public Mono<Long> purger() {
        Instant maintenant = horloge.instant();
        return memoire.purger(maintenant.minus(CONSERVATION), maintenant.minus(ABANDON));
    }
}
