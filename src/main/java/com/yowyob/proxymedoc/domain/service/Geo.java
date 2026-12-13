package com.yowyob.proxymedoc.domain.service;

/** Calculs géographiques simples ; l'application est limitée au Cameroun. */
public final class Geo {

    private static final double RAYON_TERRE_KM = 6371.0;
    /** Rectangle englobant le Cameroun (avec une petite marge aux frontières). */
    private static final double CM_LAT_MIN = 1.60, CM_LAT_MAX = 13.10;
    private static final double CM_LON_MIN = 8.40, CM_LON_MAX = 16.20;

    private Geo() {
    }

    /** Distance à vol d'oiseau (formule de Haversine), en km. */
    public static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return RAYON_TERRE_KM * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    /** Vrai si le point est au Cameroun (test sur le rectangle englobant, suffisant pour l'appli). */
    public static boolean estAuCameroun(double lat, double lon) {
        return lat >= CM_LAT_MIN && lat <= CM_LAT_MAX && lon >= CM_LON_MIN && lon <= CM_LON_MAX;
    }

    /** Lève une IllegalArgumentException (→ 400) si le point n'est pas au Cameroun. */
    public static void exigerCameroun(double lat, double lon, String quoi) {
        if (!estAuCameroun(lat, lon)) {
            throw new IllegalArgumentException(quoi + " doit être située au Cameroun");
        }
    }
}
