package com.yowyob.proxymedoc.adapter.out.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import com.yowyob.proxymedoc.domain.model.LignePrescription;

@Table("ligne_prescription")
public class LignePrescriptionEntity extends LignePrescription {

    @Override
    @Id
    public Long getId() {
        return super.getId();
    }
}
