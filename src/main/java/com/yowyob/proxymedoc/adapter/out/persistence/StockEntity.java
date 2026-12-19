package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.ReadOnlyProperty;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Stock;

/**
 * Correspondance de {@link Stock} avec la table « stock » (le domaine reste sans annotation).
 * Les quantités sont en lecture seule : un {@code save} ne peut pas écraser un mouvement (bloc 2)
 * ni un blocage (bloc 4) fait entre-temps ; elles ne changent que par des UPDATE conditionnels.
 */
@Table("stock")
public class StockEntity extends Stock {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }

    @ReadOnlyProperty
    @Override
    public Integer getQuantiteDisponible() {
        return super.getQuantiteDisponible();
    }

    @ReadOnlyProperty
    @Override
    public Integer getQuantiteBloquee() {
        return super.getQuantiteBloquee();
    }

    /** Verrou optimiste : les UPDATE conditionnels (mouvements, blocages) l'incrémentent aussi. */
    @Version
    private Long version;

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
