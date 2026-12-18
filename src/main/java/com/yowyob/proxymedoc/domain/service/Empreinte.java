package com.yowyob.proxymedoc.domain.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Empreinte SHA-256 en hexadécimal (64 caractères). */
public final class Empreinte {

    private Empreinte() {
    }

    public static String sha256(byte[] contenu) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(contenu));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }

    public static String sha256(String texte) {
        return sha256(texte.getBytes(StandardCharsets.UTF_8));
    }
}
