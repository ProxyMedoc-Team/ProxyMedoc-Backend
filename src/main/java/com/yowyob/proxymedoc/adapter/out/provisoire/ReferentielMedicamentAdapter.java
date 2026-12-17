package com.yowyob.proxymedoc.adapter.out.provisoire;

import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.ReferentielPort;
import com.yowyob.proxymedoc.domain.model.ProduitReference;
import reactor.core.publisher.Mono;

/**
 * PROVISOIRE, en attendant le référentiel commun (REF-01, bloc Catalogue) : les produits sont lus
 * dans la table « medicament » actuelle. Le bloc Catalogue remplacera cet adaptateur sans que le
 * bloc Ordonnances change.
 */
@Component
class ReferentielMedicamentAdapter implements ReferentielPort {

    private final MedicamentRepositoryPort medicaments;

    ReferentielMedicamentAdapter(MedicamentRepositoryPort medicaments) {
        this.medicaments = medicaments;
    }

    @Override
    public Mono<ProduitReference> trouver(Long id) {
        if (id == null) {
            return Mono.empty();
        }
        return medicaments.findById(id).map(m -> new ProduitReference(m.getId(), m.getDenomination(),
                m.getFormeGalenique(), m.getDosage(), Boolean.TRUE.equals(m.getExigeOrdonnance())));
    }
}
