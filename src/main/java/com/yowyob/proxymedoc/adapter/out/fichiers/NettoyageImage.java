package com.yowyob.proxymedoc.adapter.out.fichiers;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import com.yowyob.proxymedoc.domain.exception.TypeFichierRefuseException;

/**
 * Réencode une photo JPEG ou PNG à partir de ses seuls pixels : les métadonnées (EXIF, position
 * GPS, modèle d'appareil, miniatures…) ne sont pas recopiées.
 */
final class NettoyageImage {

    /** Assez haut pour qu'une ordonnance photographiée reste lisible. */
    private static final float QUALITE_JPEG = 0.92f;

    private NettoyageImage() {
    }

    static byte[] sansMetadonnees(byte[] contenu, String extension) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(contenu));
            if (image == null) {
                throw new TypeFichierRefuseException("Image illisible ou corrompue");
            }
            return "png".equals(extension) ? png(image) : jpeg(image);
        } catch (IOException e) {
            throw new TypeFichierRefuseException("Image illisible ou corrompue");
        }
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ImageIO.write(image, "png", sortie);
        return sortie.toByteArray();
    }

    private static byte[] jpeg(BufferedImage source) throws IOException {
        // JPEG n'a pas de canal alpha : on aplatit au besoin.
        BufferedImage image = source;
        if (source.getColorModel().hasAlpha() || source.getType() == BufferedImage.TYPE_CUSTOM) {
            image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
            image.createGraphics().drawImage(source, 0, 0, java.awt.Color.WHITE, null);
        }
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        ImageWriter writer = writers.next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(QUALITE_JPEG);
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        try (ImageOutputStream flux = ImageIO.createImageOutputStream(sortie)) {
            writer.setOutput(flux);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return sortie.toByteArray();
    }
}
