package com.yowyob.proxymedoc.adapter.in.web.security;

import com.yowyob.proxymedoc.domain.model.Utilisateur;

/**
 * Utilisateur authentifié par un jeton Kernel. {@code utilisateur} est null tant qu'il n'a pas de
 * profil ProxyMédoc (compte Kernel créé ailleurs, inscription à terminer).
 */
public record SessionUtilisateur(String subject, String email, Utilisateur utilisateur, String jeton) {
}
