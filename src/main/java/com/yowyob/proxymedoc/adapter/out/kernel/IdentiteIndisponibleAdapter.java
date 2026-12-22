package com.yowyob.proxymedoc.adapter.out.kernel;

import com.yowyob.proxymedoc.application.port.out.IdentiteKernelPort;
import com.yowyob.proxymedoc.domain.exception.ServiceIndisponibleException;
import reactor.core.publisher.Mono;

/** Ni clé Kernel ni mode développement : la connexion par mot de passe est indisponible. */
public class IdentiteIndisponibleAdapter implements IdentiteKernelPort {

    private static final String MESSAGE = "Connexion indisponible : la clé Kernel (KERNEL_API_KEY) n'est pas configurée";

    @Override
    public boolean disponible() {
        return false;
    }

    @Override
    public Mono<Verification> envoyerVerification(Canal canal, String destinataire, String accessToken) {
        return Mono.error(new ServiceIndisponibleException(MESSAGE));
    }

    @Override
    public Mono<Void> confirmerVerification(Canal canal, String preuve, String code, String accessToken) {
        return Mono.error(new ServiceIndisponibleException(MESSAGE));
    }

    @Override
    public Mono<Jetons> connexion(String email, String motDePasse) {
        return Mono.error(new ServiceIndisponibleException(MESSAGE));
    }

    @Override
    public Mono<Jetons> inscription(NouveauCompte compte) {
        return Mono.error(new ServiceIndisponibleException(MESSAGE));
    }

    @Override
    public Mono<Jetons> rafraichir(String refreshToken) {
        return Mono.error(new ServiceIndisponibleException(MESSAGE));
    }

    @Override
    public Mono<Void> deconnexion(String accessToken, String refreshToken) {
        return Mono.empty();
    }
}
