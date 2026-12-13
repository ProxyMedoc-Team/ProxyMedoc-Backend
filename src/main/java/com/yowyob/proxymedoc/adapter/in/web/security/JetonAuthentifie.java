package com.yowyob.proxymedoc.adapter.in.web.security;

import java.util.Collection;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

/** Authentification issue d'un jeton vérifié ; le principal est la {@link SessionUtilisateur}. */
public class JetonAuthentifie extends AbstractAuthenticationToken {

    private final SessionUtilisateur session;

    public JetonAuthentifie(SessionUtilisateur session, Collection<? extends GrantedAuthority> autorites) {
        super(autorites);
        this.session = session;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return session.jeton();
    }

    @Override
    public SessionUtilisateur getPrincipal() {
        return session;
    }

    @Override
    public String getName() {
        return session.subject();
    }
}
