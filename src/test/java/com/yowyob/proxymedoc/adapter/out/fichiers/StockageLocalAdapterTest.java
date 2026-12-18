package com.yowyob.proxymedoc.adapter.out.fichiers;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.yowyob.proxymedoc.domain.exception.FichierTropVolumineuxException;
import com.yowyob.proxymedoc.domain.exception.TypeFichierRefuseException;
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
                .expectError(TypeFichierRefuseException.class).verify();
    }

    @Test
    void refuseUneExtensionInterdite() {
        StepVerifier.create(adapter().stocker(new FichierEnvoye("script.exe", PDF), "x", "y", TypeFichier.DOCUMENT))
                .expectError(TypeFichierRefuseException.class).verify();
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

    @Test
    void uneOrdonnanceDePlusDeCinqMoEstRefusee() {
        byte[] gros = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(PDF, 0, gros, 0, PDF.length);
        StepVerifier.create(adapter().stocker(new FichierEnvoye("o.pdf", gros), "ordonnances", "fichiers", TypeFichier.ORDONNANCE))
                .expectError(FichierTropVolumineuxException.class).verify();
    }

    @Test
    void uneOrdonnanceEnWebpEstRefusee() {
        byte[] webp = {'R', 'I', 'F', 'F', 0, 0, 0, 0};
        StepVerifier.create(adapter().stocker(new FichierEnvoye("o.webp", webp), "ordonnances", "fichiers", TypeFichier.ORDONNANCE))
                .expectError(TypeFichierRefuseException.class).verify();
    }

    @Test
    void lesMetadonneesExifDUnePhotoDOrdonnanceSontRetirees() throws Exception {
        byte[] jpeg = avecExif(jpegSimple());
        assertThat(new String(jpeg, StandardCharsets.ISO_8859_1)).contains("Exif");

        String url = adapter().stocker(new FichierEnvoye("ordo.jpg", jpeg), "ordonnances", "fichiers", TypeFichier.ORDONNANCE).block();

        byte[] stocke = adapter().lire(url).block().contenu();
        assertThat(new String(stocke, StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
        assertThat(ImageIO.read(new java.io.ByteArrayInputStream(stocke))).isNotNull();
    }

    private static byte[] jpegSimple() throws Exception {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", sortie);
        return sortie.toByteArray();
    }

    /** Insère un segment APP1 « Exif » minimal juste après le marqueur de début d'image. */
    private static byte[] avecExif(byte[] jpeg) {
        byte[] tiff = {'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 0};
        int longueur = tiff.length + 2;
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        sortie.write(jpeg, 0, 2);
        sortie.write(0xFF);
        sortie.write(0xE1);
        sortie.write(longueur >> 8);
        sortie.write(longueur & 0xFF);
        sortie.write(tiff, 0, tiff.length);
        sortie.write(jpeg, 2, jpeg.length - 2);
        return sortie.toByteArray();
    }
}
