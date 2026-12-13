package com.yowyob.proxymedoc.adapter.out.fichiers;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import reactor.test.StepVerifier;

class StockageLocalAdapterTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2};
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '4'};

    @TempDir
    Path dossier;

    private StockageLocalAdapter adapter() {
        return new StockageLocalAdapter(dossier.toString());
    }

    @Test
    void stockeUnPngEtLeRelit() {
        String url = adapter().stocker(new FichierEnvoye("photo.PNG", PNG), "pharmacies", "images", TypeFichier.IMAGE).block();
        assertThat(url).startsWith("/uploads/pharmacies/images/").endsWith(".png");
        var relu = adapter().lire(url).block();
        assertThat(relu.contenu()).isEqualTo(PNG);
        assertThat(relu.contentType()).isEqualTo("image/png");
    }

    @Test
    void accepteUnPdfCommeDocumentMaisPasCommeImage() {
        StepVerifier.create(adapter().stocker(new FichierEnvoye("o.pdf", PDF), "ordonnances", "fichiers", TypeFichier.DOCUMENT))
                .expectNextMatches(u -> u.endsWith(".pdf")).verifyComplete();
        StepVerifier.create(adapter().stocker(new FichierEnvoye("o.pdf", PDF), "pharmacies", "images", TypeFichier.IMAGE))
                .expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void refuseUneExtensionInterdite() {
        StepVerifier.create(adapter().stocker(new FichierEnvoye("script.exe", PDF), "x", "y", TypeFichier.DOCUMENT))
                .expectError(IllegalArgumentException.class).verify();
    }

    @Test
    void refuseUnContenuQuiNeCorrespondPasALExtension() {
        StepVerifier.create(adapter().stocker(new FichierEnvoye("faux.png", PDF), "x", "y", TypeFichier.IMAGE))
                .expectErrorMatches(e -> e.getMessage().contains("ne correspond pas")).verify();
    }

    @Test
    void neSortJamaisDuDossierDUpload() {
        StepVerifier.create(adapter().lire("/uploads/../../etc/passwd")).verifyComplete();
        StepVerifier.create(adapter().lire("/etc/passwd")).verifyComplete();
    }
}
