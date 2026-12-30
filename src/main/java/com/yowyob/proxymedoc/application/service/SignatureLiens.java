package com.yowyob.proxymedoc.application.service;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * TEC-03 : jeton de téléchargement {@code base64url(reference).expiration.base64url(HMAC-SHA256)}.
 * La référence et l'échéance sont signées : changer l'une ou l'autre invalide le jeton. Sans
 * secret configuré, une clé aléatoire est tirée au démarrage (les liens ne survivent pas à un
 * redémarrage, et plusieurs instances doivent partager un secret configuré).
 */
public final class SignatureLiens {

    private static final Base64.Encoder ENCODEUR = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODEUR = Base64.getUrlDecoder();

    private final byte[] secret;
    private final Clock horloge;

    public SignatureLiens(String secret, Clock horloge) {
        if (secret == null || secret.isBlank()) {
            byte[] aleatoire = new byte[32];
            new SecureRandom().nextBytes(aleatoire);
            this.secret = aleatoire;
        } else {
            this.secret = secret.getBytes(StandardCharsets.UTF_8);
        }
        this.horloge = horloge;
    }

    public String signer(String reference, Instant expiration) {
        String charge = ENCODEUR.encodeToString(reference.getBytes(StandardCharsets.UTF_8)) + "." + expiration.getEpochSecond();
        return charge + "." + ENCODEUR.encodeToString(hmac(charge));
    }

    /** Référence signée par ce jeton, s'il est intact et non expiré. */
    public Optional<String> verifier(String jeton) {
        if (jeton == null || jeton.length() > 2048) {
            return Optional.empty();
        }
        String[] parties = jeton.split("\\.");
        if (parties.length != 3) {
            return Optional.empty();
        }
        try {
            String charge = parties[0] + "." + parties[1];
            if (!MessageDigest.isEqual(hmac(charge), DECODEUR.decode(parties[2]))) {
                return Optional.empty();
            }
            if (Instant.ofEpochSecond(Long.parseLong(parties[1])).isBefore(horloge.instant())) {
                return Optional.empty();
            }
            return Optional.of(new String(DECODEUR.decode(parties[0]), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private byte[] hmac(String charge) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(charge.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Signature des liens impossible", e);
        }
    }
}
