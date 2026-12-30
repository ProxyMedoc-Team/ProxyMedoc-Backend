package com.yowyob.proxymedoc.domain.model;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Calcul déterministe SHA-256 de la liste blanche et de l'empreinte précédente. */
public final class EmpreinteAudit {

    private EmpreinteAudit() {
    }

    public static String calculer(EvenementAudit evenement, String empreintePrecedente) {
        try {
            ByteArrayOutputStream octets = new ByteArrayOutputStream();
            try (DataOutputStream sortie = new DataOutputStream(octets)) {
                chaine(sortie, evenement.id().toString());
                chaine(sortie, evenement.acteurId());
                chaine(sortie, evenement.role());
                chaine(sortie, evenement.contexteType());
                chaine(sortie, evenement.contexteId());
                chaine(sortie, evenement.objetType());
                chaine(sortie, evenement.objetId());
                chaine(sortie, evenement.action());
                chaine(sortie, evenement.ancienStatut());
                chaine(sortie, evenement.nouveauStatut());
                sortie.writeLong(evenement.dateUtc().getEpochSecond());
                sortie.writeInt(evenement.dateUtc().getNano());
                chaine(sortie, evenement.correlationId());
                chaine(sortie, evenement.ip());
                chaine(sortie, evenement.application());
                chaine(sortie, empreintePrecedente);
            }
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(octets.toByteArray()));
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Impossible de calculer l'empreinte d'audit", e);
        }
    }

    private static void chaine(DataOutputStream sortie, String valeur) throws IOException {
        if (valeur == null) {
            sortie.writeInt(-1);
            return;
        }
        byte[] octets = valeur.getBytes(StandardCharsets.UTF_8);
        sortie.writeInt(octets.length);
        sortie.write(octets);
    }
}
