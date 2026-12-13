package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Utilisateur;

/** Correspondance de {@link Utilisateur} avec la table « utilisateur » (le domaine reste sans annotation). */
@Table("utilisateur")
public class UtilisateurEntity extends Utilisateur {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
