package com.yowyob.proxymedoc.adapter.out.fichiers;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.yowyob.proxymedoc.application.port.out.StockageFichiersPort;
import com.yowyob.proxymedoc.domain.exception.FichierTropVolumineuxException;
import com.yowyob.proxymedoc.domain.exception.TypeFichierRefuseException;
import com.yowyob.proxymedoc.domain.model.FichierEnvoye;
import com.yowyob.proxymedoc.domain.model.TypeFichier;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Stockage sur disque, sous {@code app.upload-dir} (./uploads par défaut). Le contenu réel du
 * fichier (signature binaire) doit correspondre à l'extension annoncée.
 */
@Component
public class StockageLocalAdapter implements StockageFichiersPort {

    private static final String PREFIXE = "/uploads/";

    /** Signatures binaires (magic numbers) attendues pour chaque extension. */
    private static final Map<String, byte[]> SIGNATURES = Map.of(
            "pdf", new byte[]{'%', 'P', 'D', 'F'},
            "png", new byte[]{(byte) 0x89, 'P', 'N', 'G'},
            "jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF},
            "jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF},
            "webp", new byte[]{'R', 'I', 'F', 'F'});

    private final Path racine;

    public StockageLocalAdapter(@Value("${app.upload-dir:uploads}") String dossier) {
        this.racine = Paths.get(dossier).toAbsolutePath().normalize();
    }

    @Override
    public Mono<String> stocker(FichierEnvoye fichier, String zone, String dossier, TypeFichier type) {
        if (fichier == null || fichier.estVide()) {
            return Mono.error(new IllegalArgumentException("Fichier vide"));
        }
        if (fichier.contenu().length > type.tailleMaxOctets()) {
            return Mono.error(new FichierTropVolumineuxException(
                    "Fichier trop volumineux (" + type.tailleMaxMo() + " Mo maximum)"));
        }
        String extension = extension(fichier.nomOriginal());
        if (!type.extensions().contains(extension)) {
            return Mono.error(new TypeFichierRefuseException("Type de fichier non autorisé : ." + extension
                    + " (autorisés : " + String.join(", ", type.extensions().stream().sorted().toList()) + ")"));
        }
        if (!signatureAttendue(fichier.contenu(), extension)) {
            return Mono.error(new TypeFichierRefuseException(
                    "Le contenu du fichier ne correspond pas à son extension (." + extension + ")"));
        }
        return Mono.fromCallable(() -> {
            byte[] contenu = type == TypeFichier.ORDONNANCE && !"pdf".equals(extension)
                    ? NettoyageImage.sansMetadonnees(fichier.contenu(), extension)
                    : fichier.contenu();
            Path cible = racine.resolve(zone).resolve(dossier).normalize();
            if (!cible.startsWith(racine)) {
                throw new IllegalArgumentException("Dossier de stockage invalide");
            }
            Files.createDirectories(cible);
            String nom = UUID.randomUUID() + "." + extension;
            Files.write(cible.resolve(nom), contenu);
            return PREFIXE + zone + "/" + dossier + "/" + nom;
        }).subscribeOn(Schedulers.boundedElastic());
    }

    /** Refuse tout chemin qui sortirait du dossier d'upload. */
    @Override
    public Mono<FichierStocke> lire(String reference) {
        if (reference == null || !reference.startsWith(PREFIXE)) {
            return Mono.empty();
        }
        Path fichier = racine.resolve(reference.substring(PREFIXE.length())).normalize();
        if (!fichier.startsWith(racine)) {
            return Mono.empty();
        }
        return Mono.fromCallable(() -> Files.isRegularFile(fichier)
                        ? new FichierStocke(Files.readAllBytes(fichier), contentType(fichier.getFileName().toString()))
                        : null)
                .onErrorMap(IOException.class, UncheckedIOException::new)
                .subscribeOn(Schedulers.boundedElastic());
    }

    static String contentType(String nom) {
        return switch (extension(nom)) {
            case "pdf" -> "application/pdf";
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "webp" -> "image/webp";
            default -> "application/octet-stream";
        };
    }

    private static String extension(String nom) {
        if (nom == null || !nom.contains(".")) {
            return "";
        }
        return nom.substring(nom.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean signatureAttendue(byte[] contenu, String extension) {
        byte[] signature = SIGNATURES.get(extension);
        return signature != null && contenu.length >= signature.length
                && Arrays.equals(Arrays.copyOf(contenu, signature.length), signature);
    }
}
