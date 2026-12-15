package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Recherche;

/** Correspondance de {@link Recherche} avec la table « recherche » (le domaine reste sans annotation). */
@Table("recherche")
public class RechercheEntity extends Recherche {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
