package com.yowyob.proxymedoc.adapter.out.provisoire;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.HabilitationPort;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;

/**
 * PROVISOIRE, en attendant les habilitations (IDN-04/05, bloc Comptes et droits) : un médecin est
 * habilité si son compte a le rôle MEDECIN <b>et</b> si son email figure dans
 * {@code MEDECINS_HABILITES}, liste tenue par l'exploitant. S'inscrire comme médecin ne suffit donc
 * pas pour prescrire.
 */
@Component
class HabilitationParConfigurationAdapter implements HabilitationPort {

    private final Set<String> habilites;

    HabilitationParConfigurationAdapter(@Value("${app.medecins.habilites:}") String liste) {
        this.habilites = Arrays.stream(liste.split(","))
                .map(e -> e.trim().toLowerCase(Locale.ROOT))
                .filter(e -> !e.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Mono<Boolean> estMedecinHabilite(Utilisateur medecin) {
        return Mono.just(medecin != null && medecin.estMedecin() && medecin.getEmail() != null
                && habilites.contains(medecin.getEmail().trim().toLowerCase(Locale.ROOT)));
    }
}
