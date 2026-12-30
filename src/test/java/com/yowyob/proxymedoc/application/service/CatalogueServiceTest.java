package com.yowyob.proxymedoc.application.service;

import com.yowyob.proxymedoc.application.port.out.EvenementsPort;
import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.MouvementStockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort.EtatMouvement;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.exception.AccesRefuseException;
import com.yowyob.proxymedoc.domain.exception.TransitionInterditeException;
import com.yowyob.proxymedoc.domain.model.Medicament;
import com.yowyob.proxymedoc.domain.model.MouvementStock;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.Stock;
import com.yowyob.proxymedoc.domain.model.TypeMouvement;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CatalogueServiceTest {

    private MedicamentRepositoryPort medicaments;
    private StockRepositoryPort stocks;
    private MouvementStockRepositoryPort mouvements;
    private CatalogueService service;

    @BeforeEach
    void setUp() {
        medicaments = mock(MedicamentRepositoryPort.class);
        stocks = mock(StockRepositoryPort.class);
        mouvements = mock(MouvementStockRepositoryPort.class);
        PharmacieRepositoryPort pharmacies = mock(PharmacieRepositoryPort.class);
        EvenementsPort evenements = mock(EvenementsPort.class);
        when(evenements.publier(any())).thenReturn(Mono.empty());
        service = new CatalogueService(medicaments, stocks, pharmacies, mock(StockageFichiersPort.class),
                new GestionStock(stocks, mouvements, evenements, AuditMetierTestSupport.succes()), AuditMetierTestSupport.succes());
        when(mouvements.save(any())).thenAnswer(inv -> {
            MouvementStock mouvement = inv.getArgument(0);
            mouvement.setId(80L);
            return Mono.just(mouvement);
        });
        when(pharmacies.findById(any())).thenReturn(Mono.just(pharmacie(10, StatutPharmacie.VALIDEE)));
        when(medicaments.save(any())).thenAnswer(inv -> {
            Medicament m = inv.getArgument(0);
            if (m.getId() == null) m.setId(77L);
            return Mono.just(m);
        });
        when(stocks.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(medicaments.findById(5L)).thenReturn(Mono.just(medicament(5, 10L, "Amoxicilline", "500 mg")));
        when(medicaments.findByPharmacieId(10L)).thenReturn(Flux.just(medicament(5, 10L, "Amoxicilline", "500 mg")));
    }

    @Test
    void anciennesRoutes_memeRegleDeDoublonQueLesOffres() {
        Medicament doublon = new Medicament();
        doublon.setDenomination("AMOXICILLINE");
        doublon.setDosage("500mg");
        StepVerifier.create(service.creer(pharmacien(2, 10L), doublon, 0, 800, null, null))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("existe déjà"))
                .verify();
        verify(medicaments, never()).save(any());

        // Une fiche modifiée ne se prend pas pour son propre doublon.
        Medicament memeFiche = medicament(5, 10L, "Amoxicilline", "500 mg");
        memeFiche.setDescription("Antibiotique");
        StepVerifier.create(service.modifier(pharmacien(2, 10L), 5L, memeFiche)).expectNextCount(1).verifyComplete();
    }

    @Test
    void laCreationAjouteAuCatalogueDuPharmacienAvecPrixEtStock() {
        Medicament fiche = new Medicament();
        fiche.setDenomination(" Doliprane ");
        fiche.setPharmacieId(999L);
        when(stocks.appliquerMouvement(any(), eq(12), isNull())).thenReturn(Mono.just(new EtatMouvement(0, 12, 0, 0)));
        when(stocks.findById(any())).thenReturn(Mono.just(stock(1, 77L, 10L, 12, 800)));
        var f = service.creer(pharmacien(2, 10L), fiche, 12, 800, null, null).block();
        assertThat(f.medicament().getPharmacieId()).isEqualTo(10L);
        assertThat(f.medicament().getDenomination()).isEqualTo("Doliprane");
        assertThat(f.pharmacieNom()).isEqualTo("Pharmacie 10");
        ArgumentCaptor<Stock> stock = ArgumentCaptor.forClass(Stock.class);
        verify(stocks).save(stock.capture());
        // Le stock initial passe par un mouvement ENTREE historisé.
        assertThat(stock.getValue().getPrixUnitaire()).isEqualTo(800);
        ArgumentCaptor<MouvementStock> mv = ArgumentCaptor.forClass(MouvementStock.class);
        verify(mouvements).save(mv.capture());
        assertThat(mv.getValue().getType()).isEqualTo(TypeMouvement.ENTREE);
        assertThat(mv.getValue().getQuantite()).isEqualTo(12);
        assertThat(mv.getValue().getAuteurId()).isEqualTo(2L);
    }

    @Test
    void sansPharmacieOnNePeutPasCreer() {
        StepVerifier.create(service.creer(patient(1), new Medicament(), 1, 1, null, null))
                .expectError(AccesRefuseException.class).verify();
    }

    @Test
    void unPharmacienNeModifiePasLeCatalogueDUnAutre() {
        StepVerifier.create(service.modifier(pharmacien(3, 99L), 5L, new Medicament()))
                // IDN-07 : l'objet d'un tiers est masqué (404), on ne révèle pas qu'il existe.
                .expectError(com.yowyob.proxymedoc.domain.exception.RessourceMasqueeException.class).verify();
    }

    @Test
    void lAdminPeutModererUneFiche() {
        Medicament corrige = new Medicament();
        corrige.setDenomination("Amoxicilline 500");
        assertThat(service.modifier(admin(9), 5L, corrige).block().medicament().getDenomination()).isEqualTo("Amoxicilline 500");
    }

    @Test
    void retirerDesactiveLOffreSansRienSupprimer() {
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(stock(1, 5L, 10L, 3, 100)));
        service.retirer(pharmacien(2, 10L), 5L).block();
        ArgumentCaptor<Stock> stock = ArgumentCaptor.forClass(Stock.class);
        verify(stocks).save(stock.capture());
        assertThat(stock.getValue().estActive()).isFalse();
        verify(medicaments, never()).delete(any());
    }

    @Test
    void lAncienneRouteDeStockFaitUnInventaireRefuseSousLeStockReserve() {
        Stock s = stock(1, 5L, 10L, 5, 100);
        s.setQuantiteBloquee(3);
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(s));
        when(stocks.appliquerMouvement(eq(1L), isNull(), eq(2))).thenReturn(Mono.empty());
        StepVerifier.create(service.majStock(pharmacien(2, 10L), 5L, 2, null, null))
                .expectError(TransitionInterditeException.class).verify();
        verify(mouvements, never()).save(any());
    }

    @Test
    void lAncienneRouteDeStockSansQuantiteNeFaitAucunMouvement() {
        when(stocks.findByMedicamentIdAndPharmacieId(5L, 10L)).thenReturn(Mono.just(stock(1, 5L, 10L, 5, 100)));
        Stock s = service.majStock(pharmacien(2, 10L), 5L, null, 1250, 4).block();
        assertThat(s.getPrixUnitaire()).isEqualTo(1250);
        assertThat(s.getSeuilAlerte()).isEqualTo(4);
        verify(stocks, never()).appliquerMouvement(any(), any(), any());
    }

    @Test
    void lesSuggestionsIgnorentLesAccentsEtDedoublonnent() {
        when(medicaments.findAll()).thenReturn(Flux.just(
                medicament(1, 10L, "Paracétamol", "500 mg"),
                medicament(2, 11L, "Paracetamol", "500 mg"),
                medicament(3, 11L, "Ibuprofène", "400 mg")));
        assertThat(service.suggestions("paracetamol 500").block()).hasSize(1);
    }
}
