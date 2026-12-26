package com.yowyob.proxymedoc.application.service;

import org.mockito.ArgumentMatcher;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.evenement.Cible;
import com.yowyob.proxymedoc.domain.model.evenement.Evenement;
import com.yowyob.proxymedoc.domain.service.MessagesNeutres;

/**
 * Matchers de test : l'événement publié par un service produit-il, une fois traduit par le bloc 5
 * ({@link MessagesNeutres}), la notification attendue ?
 */
final class Notifie {

    private Notifie() {
    }

    /** Au moins une notification vers cette cible, de ce type, dont le texte contient l'extrait (null : tout texte). */
    static ArgumentMatcher<Evenement> vers(Cible cible, TypeNotification type, String extrait) {
        return e -> e != null && MessagesNeutres.pour(e).stream().anyMatch(n -> n.cible().equals(cible)
                && (type == null || n.type() == type)
                && (extrait == null || n.message().contains(extrait)));
    }

    /** Au moins une notification vers une cible de ce genre (compte, officine, admins). */
    static ArgumentMatcher<Evenement> versGenre(Class<? extends Cible> genre) {
        return e -> e != null && MessagesNeutres.pour(e).stream().anyMatch(n -> genre.isInstance(n.cible()));
    }

    /** Au moins une notification dont le texte contient l'extrait. */
    static ArgumentMatcher<Evenement> texte(String extrait) {
        return e -> e != null && MessagesNeutres.pour(e).stream().anyMatch(n -> n.message().contains(extrait));
    }

    static Cible compte(long id) {
        return new Cible.Compte(id);
    }

    static Cible officine(long id) {
        return new Cible.Officine(id);
    }

    static Cible admins() {
        return new Cible.Admins();
    }
}
