package com.yowyob.proxymedoc.adapter.out.persistence;

import java.time.LocalDateTime;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort;
import com.yowyob.proxymedoc.application.port.out.EnvoiNotificationPort;
import com.yowyob.proxymedoc.domain.model.Notification;
import com.yowyob.proxymedoc.domain.model.NotificationRecue;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * Notifications dans la table locale {@code notification} : mode par défaut tant que l'envoi par le
 * Kernel n'est pas activé ({@code app.notifications.kernel.enabled}).
 */
@Repository
@ConditionalOnProperty(name = "app.notifications.kernel.enabled", havingValue = "false", matchIfMissing = true)
class NotificationsLocalesAdapter implements EnvoiNotificationPort, BoiteReceptionPort {

    /** Le même événement rejoué pour le même destinataire ne crée pas de seconde ligne. */
    private static final String INSERER = """
            INSERT INTO notification (destinataire_id, type, message, date_envoi, est_lue, cle)
            VALUES (:destinataire, :type, :message, :date, FALSE, :cle)
            ON CONFLICT (cle) WHERE cle IS NOT NULL DO NOTHING
            """;

    private final NotificationR2dbcRepository repository;
    private final DatabaseClient db;

    NotificationsLocalesAdapter(NotificationR2dbcRepository repository, DatabaseClient db) {
        this.repository = repository;
        this.db = db;
    }

    @Override
    public Mono<Void> envoyer(Utilisateur destinataire, TypeNotification type, String message, String cle) {
        return db.sql(INSERER)
                .bind("destinataire", destinataire.getId())
                .bind("type", type.name())
                .bind("message", message)
                .bind("date", LocalDateTime.now())
                .bind("cle", cle)
                .then();
    }

    @Override
    public Mono<Page<NotificationRecue>> page(Lecteur lecteur, boolean nonLuesSeulement, Pagination pagination) {
        Long id = lecteur.utilisateur().getId();
        PageRequest demande = PageRequest.of(pagination.page(), pagination.taille());
        boolean anciennes = pagination.inverse(true);
        var contenu = (nonLuesSeulement
                ? (anciennes ? repository.findByDestinataireIdAndEstLueFalseOrderByDateEnvoiAscIdAsc(id, demande)
                        : repository.findByDestinataireIdAndEstLueFalseOrderByDateEnvoiDescIdDesc(id, demande))
                : (anciennes ? repository.findByDestinataireIdOrderByDateEnvoiAscIdAsc(id, demande)
                        : repository.findByDestinataireIdOrderByDateEnvoiDescIdDesc(id, demande)))
                .map(NotificationsLocalesAdapter::recue)
                .collectList();
        var total = nonLuesSeulement ? repository.countByDestinataireIdAndEstLueFalse(id)
                : repository.countByDestinataireId(id);
        return Mono.zip(contenu, total)
                .map(t -> new Page<>(t.getT1(), pagination.page(), pagination.taille(), t.getT2()));
    }

    @Override
    public Mono<Long> nombreNonLues(Lecteur lecteur) {
        return repository.countByDestinataireIdAndEstLueFalse(lecteur.utilisateur().getId());
    }

    @Override
    public Mono<Boolean> marquerLue(Lecteur lecteur, String id) {
        Long numero = numero(id);
        if (numero == null) {
            return Mono.just(false);
        }
        return repository.marquerLue(numero, lecteur.utilisateur().getId()).map(n -> n > 0);
    }

    @Override
    public Mono<Long> marquerToutesLues(Lecteur lecteur) {
        return repository.marquerToutesLues(lecteur.utilisateur().getId());
    }

    private static NotificationRecue recue(Notification n) {
        return new NotificationRecue(String.valueOf(n.getId()), n.getType(), n.getMessage(), n.getDateEnvoi(),
                Boolean.TRUE.equals(n.getEstLue()));
    }

    private static Long numero(String id) {
        try {
            return id == null ? null : Long.valueOf(id);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
