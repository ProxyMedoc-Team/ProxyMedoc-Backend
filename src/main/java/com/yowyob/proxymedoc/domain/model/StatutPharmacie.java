package com.yowyob.proxymedoc.domain.model;

public enum StatutPharmacie {
    EN_ATTENTE,
    VALIDEE,
    SUSPENDUE,
    REJETEE;

    /** Libellé historique attendu par le frontend (« active », « attente »...). */
    public String libelleFrontend() {
        return switch (this) {
            case VALIDEE -> "active";
            case SUSPENDUE -> "suspendue";
            case REJETEE -> "rejetee";
            case EN_ATTENTE -> "attente";
        };
    }
}
