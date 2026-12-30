package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.ModificationOffre;
import com.yowyob.proxymedoc.application.port.in.OffresUseCase.NouvelleOffre;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.MouvementStockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.IntrouvableException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.Pagination;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class OffreServiceTest {

    private MedicamentRepositoryPort medicaments;
    private StockRepositoryPort stocks;
    private PharmacieRepositoryPort pharmacies;
    private OffreService service;
    private Stock amox;
    private Stock para;
    private Stock ibu;

    @BeforeEach
    void setUp() {
        medicaments = mock(MedicamentRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        pharmacies = mock(PharmacieRepositoryPort.class);
        service = new OffreService(medicaments, stocks, mock(MouvementStockRepositoryPort.class), pharmacies,
                mock(GestionStock.class), AuditMetierTestSupport.succes());
        Medicament mAmox = medicament(5, 10L, "Amoxicilline", "500 mg");
        Medicament mPara = medicament(6, 10L, "Paracétamol", "500 mg");
        Medicament mIbu = medicament(7, 10L, "Ibuprofène", "400 mg");
        amox = stock(1, 5L, 10L, 20, 900);
        para = stock(2, 6L, 10L, 2, 250);
        para.setSeuilAlerte(5);
        ibu = stock(3, 7L, 10L, 8, 1800);
        ibu.modifierOffre(null, false, null, null);
        when(medicaments.findByPharmacieId(10L)).thenReturn(Flux.just(mAmox, mPara, mIbu));
        when(stocks.findByPharmacieId(10L)).thenReturn(Flux.just(amox, para, ibu));
        when(medicaments.findById(5L)).thenReturn(Mono.just(mAmox));
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(amox));
        when(stocks.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(medicaments.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
    }

    @Test
    void laListeDeLOfficineSeFiltreEtSePagine() {
        var page = service.mesOffres(pharmacien(2, 10L), null, null, null, Pagination.de(0, 2)).block();
        assertThat(page.total()).isEqualTo(3);
        assertThat(page.pages()).isEqualTo(2);
        assertThat(page.contenu()).extracting(o -> o.medicament().getDenomination()).containsExactly("Amoxicilline", "Ibuprofène");
        assertThat(service.mesOffres(pharmacien(2, 10L), "paracetamol", null, null, Pagination.de(0, 20)).block().total())
                .isEqualTo(1);
        assertThat(service.mesOffres(pharmacien(2, 10L), null, null, true, Pagination.de(0, 20)).block().contenu())
                .extracting(o -> o.medicament().getId()).containsExactly(6L);
    }

    @Test
    void laListeDeLOfficineSeTrieParDisponibleOuParPrix() {
        var parDisponible = service.mesOffres(pharmacien(2, 10L), null, null, null,
                Pagination.de(0, 20, com.yowyob.proxymedoc.domain.model.Tri.decroissant("disponible"))).block();
        assertThat(parDisponible.contenu()).extracting(o -> o.medicament().getId()).containsExactly(5L, 7L, 6L);
        var parPrix = service.mesOffres(pharmacien(2, 10L), null, null, null,
                Pagination.de(0, 20, com.yowyob.proxymedoc.domain.model.Tri.croissant("prix"))).block();
        assertThat(parPrix.contenu()).extracting(o -> o.medicament().getId()).containsExactly(6L, 5L, 7L);
    }

    @Test
    void desactiverEtReactiverUneOffreSontAudites() {
        var capture = AuditMetierTestSupport.capturer();
        var audite = new OffreService(medicaments, stocks, mock(MouvementStockRepositoryPort.class), pharmacies,
                mock(GestionStock.class), capture.audit());
        audite.desactiver(pharmacien(2, 10L), 5L).block();
        audite.reactiver(pharmacien(2, 10L), 5L).block();
        assertThat(capture.evenements()).extracting(e -> e.action()).containsExactly("OFFRE_DESACTIVEE", "OFFRE_REACTIVEE");
        assertThat(capture.evenements().getFirst().contexteId()).isEqualTo("10");
    }

    @Test
    void lePublicNeVoitPasLesOffresNonPublieesNiDesactivees() {
        amox.desactiver();
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        assertThat(service.offresPubliques(10L).block()).extracting(o -> o.medicament().getId()).containsExactly(6L);
        when(pharmacies.findById(11L)).thenReturn(Mono.just(pharmacie(11, StatutPharmacie.EN_ATTENTE)));
        StepVerifier.create(service.offresPubliques(11L)).expectError(IntrouvableException.class).verify();
    }

    @Test
    void unPharmacienNeTouchePasLOffreDUneAutreOfficine() {
        StepVerifier.create(service.modifier(pharmacien(3, 99L), 5L, new ModificationOffre(100L, null, null, null, null)))
                // IDN-07 : l'offre d'une autre officine est masquée (404).
                .expectError(com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException.class).verify();
        StepVerifier.create(service.desactiver(patient(1), 5L)).expectError(AccesRefuseException.class).verify();
    }

    @Test
    void laModificationNeChangeQueLesChampsFournis() {
        var o = service.modifier(pharmacien(2, 10L), 5L, new ModificationOffre(1000L, null, false, null, null)).block();
        assertThat(o.stock().getPrixUnitaire()).isEqualTo(1000);
        assertThat(o.stock().estDelivrable()).isFalse();
        assertThat(o.stock().estPubliee()).isTrue();
        assertThat(o.stock().physique()).isEqualTo(20);
        StepVerifier.create(service.modifier(pharmacien(2, 10L), 5L, new ModificationOffre(null, null, null, null, null)))
                .expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void unMemeProduitNeSeCreePasDeuxFoisDansUneOfficine() {
        Medicament doublon = new Medicament();
        doublon.setDenomination("AMOXICILLINE");
        doublon.setDosage("500 MG");
        StepVerifier.create(service.creer(pharmacien(2, 10L), new NouvelleOffre(doublon, 900L, 0, null, null, null, null)))
                .expectErrorMatches(e -> e.getMessage().contains("existe déjà")).verify();
        verify(medicaments, never()).save(any());
    }

    @Test
    void creerSansStockInitialNeFaitAucunMouvement() {
        Medicament neuf = new Medicament();
        neuf.setDenomination("Vitamine C");
        neuf.setDosage("1 g");
        var o = service.creer(pharmacien(2, 10L), new NouvelleOffre(neuf, 3000L, null, 4, false, null, "Boîte")).block();
        assertThat(o.medicament().getPharmacieId()).isEqualTo(10L);
        assertThat(o.stock().estPubliee()).isFalse();
        assertThat(o.stock().seuil()).isEqualTo(4);
        assertThat(o.stock().getUniteVente()).isEqualTo("Boîte");
        StepVerifier.create(service.creer(pharmacien(2, 10L), new NouvelleOffre(neuf, null, 0, null, null, null, null)))
                .expectError(IllegalArgumentException.class).verify();
    }

    /** Revue blocs 1-2 : une fiche sans offre ne devient jamais une offre active en douce. */
    @Test
    void uneFicheSansOffre_lectureEn404_ecritureCreeUneOffreInactive() {
        Medicament orphelin = medicament(8, 10L, "Métronidazole", "250 mg");
        when(medicaments.findById(8L)).thenReturn(Mono.just(orphelin));
        when(stocks.findByMedicamentIdAndPharmacieId(8L, 10L)).thenReturn(Mono.empty());

        StepVerifier.create(service.monOffre(pharmacien(2, 10L), 8L)).expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.mouvements(pharmacien(2, 10L), 8L, Pagination.de(0, 20)))
                .expectError(IntrouvableException.class).verify();
        StepVerifier.create(service.desactiver(pharmacien(2, 10L), 8L)).expectError(IntrouvableException.class).verify();
        verify(stocks, never()).save(any());

        var o = service.modifier(pharmacien(2, 10L), 8L, new ModificationOffre(700L, null, null, null, null)).block();
        assertThat(o.stock().estActive()).isFalse();
        assertThat(o.stock().getPrixUnitaire()).isEqualTo(700);
    }
}
