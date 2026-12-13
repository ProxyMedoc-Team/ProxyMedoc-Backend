package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.Medicament;

/** Correspondance de {@link Medicament} avec la table « medicament » (le domaine reste sans annotation). */
@Table("medicament")
public class MedicamentEntity extends Medicament {

    @Id
    @Override
    public Long getId() {
        return super.getId();
    }
}
