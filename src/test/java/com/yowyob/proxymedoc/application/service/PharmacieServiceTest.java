package com.yowyob.proxymedoc.application.service;

import static com.yowyob.proxymedoc.domain.model.Fixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.yowyob.proxymedoc.application.port.out.CartographiePort;
import com.yowyob.proxymedoc.application.port.out.MedicamentRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.PharmacieRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockRepositoryPort;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.model.InfosPharmacie;
import com.yowyob.proxymedoc.domain.model.Pharmacie;
import com.yowyob.proxymedoc.domain.model.StatutPharmacie;
import com.yowyob.proxymedoc.domain.model.TypeNotification;
import com.yowyob.proxymedoc.domain.model.Utilisateur;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class PharmacieServiceTest {

    private PharmacieRepositoryPort pharmacies;
    private CartographiePort cartographie;
    private Notificateur notificateur;
    private PharmacieService service;
    private Pharmacie pharmacie;
    private final Utilisateur pharmacien = pharmacien(2, 10L);

    @BeforeEach
    void setUp() {
        pharmacies = mock(PharmacieRepositoryPort.class);
        cartographie = mock(CartographiePort.class);
        notificateur = mock(Notificateur.class);
        service = new PharmacieService(pharmacies, mock(StockRepositoryPort.class), mock(MedicamentRepositoryPort.class),
                mock(StockageFichiersPort.class), cartographie, notificateur);
        pharmacie = pharmacie(10, StatutPharmacie.VALIDEE);
        when(pharmacies.findById(10L)).thenReturn(Mono.just(pharmacie));
        when(pharmacies.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(notificateur.notifierAdmins(any(), any())).thenReturn(Mono.empty());
        when(notificateur.notifierPharmacie(anyLong(), any(), any())).thenReturn(Mono.empty());
    }

    private static InfosPharmacie nom(String nom) {
        return new InfosPharmacie(nom, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    @Test
    void renommerUnePharmacieValideePrevientLesAdmins() {
        service.majInfos(pharmacien, nom("Pharmacie du Lac")).block();
        verify(notificateur).notifierAdmins(eq(TypeNotification.COMPTE), contains("désormais « Pharmacie du Lac »"));
    }

    @Test
    void changerLAdresseNePrevientPasLesAdmins() {
        service.majInfos(pharmacien, new InfosPharmacie(null, "5 rue X", null, null, null, null, null, null, null, null,
                null, null, null)).block();
        verify(notificateur, never()).notifierAdmins(any(), any());
    }

    @Test
    void unPatientNaPasDePharmacie() {
        StepVerifier.create(service.majInfos(patient(1), nom("X"))).expectErrorMatches(e -> e.getMessage().contains("Aucune pharmacie")).verify();
    }

    @Test
    void lAdminValideEtLaPharmacieEstPrevenue() {
        pharmacie.setStatut(StatutPharmacie.EN_ATTENTE);
        assertThat(service.changerStatut(10L, "validee", null).block().getStatut()).isEqualTo(StatutPharmacie.VALIDEE);
        verify(notificateur).notifierPharmacie(eq(10L), eq(TypeNotification.COMPTE), contains("a été validée"));
    }

    @Test
    void lItineraireEstRefuseDepuisLEtranger() {
        StepVerifier.create(service.itineraire(10L, null, 48.85, 2.35))
                .expectErrorMatches(e -> e instanceof IllegalArgumentException && e.getMessage().contains("hors du Cameroun"))
                .verify();
    }

    @Test
    void sansServiceDItineraireOnRenvoieUneLigneDroite() {
        when(cartographie.itineraire(3.87, 11.52, 3.8667, 11.5167)).thenReturn(Mono.empty());
        var r = service.itineraire(10L, null, 3.87, 11.52).block();
        assertThat(r.source()).isEqualTo("fallback");
        assertThat(r.geometrie()).hasSize(2);
    }
}
