package com.yowyob.proxymedoc.application.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import com.yowyob.proxymedoc.application.port.in.AbonneEvenements;
import com.yowyob.proxymedoc.application.port.in.NotificationsUseCase;
import com.yowyob.proxymedoc.application.port.in.Page;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort;
import com.yowyob.proxymedoc.application.port.out.BoiteReceptionPort.Lecteur;
import com.yowyob.proxymedoc.application.port.out.EnvoiNotificationPort;
import com.yowyob.proxymedoc.domain.model.NotificationRecue;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.SignalNotification;
import com.yowyob.proxymedoc.domain.model.evenement.EvenementSortant;
import com.yowyob.proxymedoc.domain.model.evenement.NotificationPrevue;
import com.yowyob.proxymedoc.domain.service.MessagesNeutres;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Bloc 5. Les autres blocs ne notifient jamais eux-mêmes : ils publient un événement, que ce
 * service reçoit après validation de leur transaction (NOT-01) ; il choisit les destinataires et
 * le texte neutre ({@link MessagesNeutres}), dépose la notification (Kernel ou table locale) et
 * pousse un signal temps réel (NOT-03). Il sert aussi la boîte de réception (NOT-02).
 */
@Service
public class NotificationService implements NotificationsUseCase, AbonneEvenements {

    private final EnvoiNotificationPort envoi;
    private final BoiteReceptionPort boite;
    private final DestinatairesNotification destinataires;
    private final FluxNotifications temps;

    public NotificationService(EnvoiNotificationPort envoi, BoiteReceptionPort boite,
                               DestinatairesNotification destinataires, FluxNotifications temps) {
        this.envoi = envoi;
        this.boite = boite;
        this.destinataires = destinataires;
        this.temps = temps;
    }

    // ------------------------------------------------------------------ NOT-01 : réception des événements

    /**
     * Un compte n'est prévenu qu'une fois par événement, même s'il figure dans plusieurs cibles
     * (ex. demandeur et personnel de l'officine). La clé « evt-{id}-{compte} » rend le dépôt
     * idempotent quand l'événement est rejoué.
     */
    @Override
    public Mono<Void> recevoir(EvenementSortant evenement) {
        List<NotificationPrevue> prevues = MessagesNeutres.pour(evenement.evenement());
        if (prevues.isEmpty()) {
            return Mono.empty();
        }
        Set<Long> dejaPrevenus = ConcurrentHashMap.newKeySet();
        return Flux.fromIterable(prevues)
                .concatMap(prevue -> destinataires.resoudre(prevue.cible())
                        .filter(u -> dejaPrevenus.add(u.getId()))
                        .concatMap(u -> envoi.envoyer(u, prevue.type(), prevue.message(),
                                        "evt-" + evenement.id() + "-" + u.getId())
                                .doOnSuccess(v -> temps.pousser(u.getId(),
                                        new SignalNotification(prevue.type(), LocalDateTime.now())))))
                .then();
    }

    // ------------------------------------------------------------------ NOT-02 : boîte de réception

    @Override
    public Mono<Page<NotificationRecue>> mesNotifications(Lecteur lecteur, boolean nonLuesSeulement,
                                                          Pagination pagination) {
        return boite.page(lecteur, nonLuesSeulement, pagination);
    }

    @Override
    public Mono<Long> nombreNonLues(Lecteur lecteur) {
        return boite.nombreNonLues(lecteur);
    }

    @Override
    public Mono<Boolean> marquerLue(Lecteur lecteur, String id) {
        return boite.marquerLue(lecteur, id);
    }

    @Override
    public Mono<Long> marquerToutesLues(Lecteur lecteur) {
        return boite.marquerToutesLues(lecteur);
    }

    // ------------------------------------------------------------------ NOT-03 : temps réel

    @Override
    public Flux<SignalNotification> flux(Lecteur lecteur) {
        return temps.abonner(lecteur.utilisateur().getId());
    }
}
