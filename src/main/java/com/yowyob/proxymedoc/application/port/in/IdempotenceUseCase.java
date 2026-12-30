package com.yowyob.proxymedoc.application.port.in;

import com.yowyob.proxymedoc.application.port.out.IdempotencePort.ReponseMemorisee;
import reactor.core.publisher.Mono;

/**
 * AUD-04 : une commande (POST, PUT, PATCH, DELETE) portant l'en-tête Idempotency-Key et rejouée
 * (réseau coupé, mode hors ligne) reçoit la même réponse sans que l'action soit refaite.
 */
public interface IdempotenceUseCase {

    /** Résultat de la réservation d'une clé. */
    sealed interface Reservation {
        /** Clé neuve : exécuter la commande puis appeler {@link #terminer}. */
        record Nouvelle() implements Reservation {
        }

        /** Même commande déjà traitée : renvoyer cette réponse. */
        record Rejeu(ReponseMemorisee reponse) implements Reservation {
        }

        /** Même commande encore en cours de traitement. */
        record EnCours() implements Reservation {
        }

        /** Clé déjà utilisée pour une autre route ou une autre méthode. */
        record Conflit() implements Reservation {
        }
    }

    Mono<Reservation> reserver(long utilisateurId, String cle, String methode, String chemin);

    /** Mémorise la réponse ; une erreur serveur (5xx) libère la clé pour permettre un nouvel essai. */
    Mono<Void> terminer(long utilisateurId, String cle, int codeHttp, String typeContenu, byte[] corps);

    Mono<Void> oublier(long utilisateurId, String cle);

    /** Purge des réponses de plus de 24 h et des réservations bloquées. */
    Mono<Long> purger();
}
