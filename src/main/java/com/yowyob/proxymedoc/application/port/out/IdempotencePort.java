package com.yowyob.proxymedoc.application.port.out;

import java.time.Instant;
import reactor.core.publisher.Mono;

/** AUD-04 : mémoire des commandes rejouables, par (utilisateur, Idempotency-Key). */
public interface IdempotencePort {

    /** Réponse mémorisée ; {@code codeHttp} est nul tant que la commande est en cours. */
    record ReponseMemorisee(String methode, String chemin, boolean enCours, Integer codeHttp, String typeContenu,
                            byte[] corps) {
    }

    /** Réserve la clé ; {@code false} si elle existe déjà (commande en cours ou terminée). */
    Mono<Boolean> reserver(long utilisateurId, String cle, String methode, String chemin);

    Mono<ReponseMemorisee> lire(long utilisateurId, String cle);

    Mono<Void> terminer(long utilisateurId, String cle, int codeHttp, String typeContenu, byte[] corps);

    /** Libère la clé (erreur serveur, réponse trop grosse) : la commande pourra être refaite. */
    Mono<Void> oublier(long utilisateurId, String cle);

    /** Supprime les réponses créées avant {@code avant} et les réservations restées en cours avant {@code enCoursAvant}. */
    Mono<Long> purger(Instant avant, Instant enCoursAvant);
}
