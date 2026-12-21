package com.yowyob.proxymedoc.domain.model;

/** IDN-04 : habilitation professionnelle demandée, liée au rôle choisi à l'inscription. */
public enum TypeHabilitation {
    /** Prescripteur : numéro d'inscription à l'Ordre des médecins. */
    MEDECIN(Role.MEDECIN),
    /** Pharmacien titulaire d'une officine : numéro d'inscription à l'Ordre des pharmaciens. */
    PHARMACIEN_TITULAIRE(Role.PHARMACIE);

    private final Role role;

    TypeHabilitation(Role role) {
        this.role = role;
    }

    public Role role() {
        return role;
    }

    /** Type correspondant au rôle du compte ; vide pour un patient ou un administrateur. */
    public static java.util.Optional<TypeHabilitation> pourRole(Role role) {
        for (TypeHabilitation t : values()) {
            if (t.role == role) {
                return java.util.Optional.of(t);
            }
        }
        return java.util.Optional.empty();
    }
}
