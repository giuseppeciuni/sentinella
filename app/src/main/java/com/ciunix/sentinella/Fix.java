package com.ciunix.sentinella;

/**
 * Una posizione del telefono: dove era quando ha sentito qualcosa, con la sua precisione. Dà la
 * distanza da un'altra posizione e la zona di circa un chilometro in cui cade, che si può tenere
 * in chiaro: dice il quartiere, non la casa.
 *
 * <p>Nessuna classe Android: tutto si collauda su un PC.
 */
final class Fix {

    /** Da dove viene: il GPS, la rete cellulare e Wi-Fi, o la fusione delle due di Android. */
    static final String GPS = "gps";
    static final String NETWORK = "network";
    static final String FUSED = "fused";

    /** Una precisione peggiore di così non dice nemmeno la città: la scarto. */
    static final float WORST_ACCURACY_M = 5000f;

    /** Lato della zona, in gradi di latitudine: 0,009 gradi sono circa un chilometro. */
    static final double ZONE_DEG = 0.009;

    private static final double EARTH_M = 6371000.0;

    final double lat;
    final double lon;
    /** Raggio entro cui sta la posizione vera, in metri, come lo stima Android. */
    final float accuracy;
    /** Ora vera della lettura, in millisecondi. */
    final long time;
    final String source;

    private Fix(double lat, double lon, float accuracy, long time, String source) {
        this.lat = lat;
        this.lon = lon;
        this.accuracy = accuracy;
        this.time = time;
        this.source = source;
    }

    /**
     * Una posizione, oppure null se i numeri non stanno in piedi: certi telefoni danno 0,0 o una
     * precisione di decine di chilometri quando non sanno nulla.
     */
    static Fix of(double lat, double lon, float accuracy, long time, String source) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || Float.isNaN(accuracy)) {
            return null;
        }
        if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            return null;
        }
        if (lat == 0 && lon == 0) {
            return null;
        }
        if (accuracy <= 0 || accuracy > WORST_ACCURACY_M || time <= 0) {
            return null;
        }
        String kind = NETWORK;
        if (GPS.equals(source) || FUSED.equals(source)) {
            kind = source;
        }
        return new Fix(lat, lon, accuracy, time, kind);
    }

    /** Distanza in metri sulla superficie della Terra (formula dell'emisenoverso). */
    double distance(Fix other) {
        return meters(lat, lon, other.lat, other.lon);
    }

    static double meters(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = p2 - p1;
        double dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
            + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_M * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    /** Vera se la lettura non è più vecchia di maxAge rispetto a now. */
    boolean freshAt(long now, long maxAge) {
        return now - time <= maxAge && time - now <= maxAge;
    }

    /**
     * La migliore fra due letture: la più recente, a meno che quella più vecchia di pochi minuti
     * sia molto più precisa. Al chiuso il GPS tace e la rete dà ±500 m: tengo il GPS di prima.
     */
    static Fix better(Fix a, Fix b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        Fix newer = a;
        Fix older = b;
        if (b.time > a.time) {
            newer = b;
            older = a;
        }
        boolean close = newer.time - older.time <= 2L * 60L * 1000L;
        if (close && older.accuracy * 2 < newer.accuracy) {
            return older;
        }
        return newer;
    }

    // ---------------------------------------------------------------- zona

    /**
     * La zona di circa un chilometro per lato: righe di latitudine larghe ZONE_DEG, divise in
     * colonne strette quanto serve a quella latitudine perché anche il lato est-ovest sia di un
     * chilometro. Due letture vicine al confine possono cadere in zone diverse: la distanza fra
     * zone si misura dai centri (zoneMeters), mai contando le zone.
     */
    String zone() {
        long row = row(lat);
        double step = lonStep(row);
        long col = (long) Math.floor((lon + 180.0) / step);
        return row + ":" + col;
    }

    /** Distanza in metri fra i centri di due zone, o -1 se una delle due non si legge. */
    static double zoneMeters(String first, String second) {
        double[] a = center(first);
        double[] b = center(second);
        if (a == null || b == null) {
            return -1;
        }
        return meters(a[0], a[1], b[0], b[1]);
    }

    /** Centro di una zona come {latitudine, longitudine}, o null se il nome è rovinato. */
    static double[] center(String zone) {
        if (zone == null || zone.length() > 24) {
            return null;
        }
        int colon = zone.indexOf(':');
        if (colon <= 0 || colon != zone.lastIndexOf(':')) {
            return null;
        }
        long row;
        long col;
        try {
            row = Long.parseLong(zone.substring(0, colon));
            col = Long.parseLong(zone.substring(colon + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        long rows = (long) Math.ceil(180.0 / ZONE_DEG);
        if (row < 0 || row >= rows || col < 0) {
            return null;
        }
        double step = lonStep(row);
        if (col * step > 360.0) {
            return null;
        }
        double centerLat = Math.min(90.0, -90.0 + (row + 0.5) * ZONE_DEG);
        double centerLon = Math.min(180.0, -180.0 + (col + 0.5) * step);
        return new double[] {centerLat, centerLon};
    }

    private static long row(double latitude) {
        long rows = (long) Math.ceil(180.0 / ZONE_DEG);
        long row = (long) Math.floor((latitude + 90.0) / ZONE_DEG);
        return Math.max(0, Math.min(rows - 1, row));
    }

    /** Larghezza in gradi di longitudine delle zone di una riga: vicino ai poli, una sola. */
    private static double lonStep(long row) {
        double middle = -90.0 + (row + 0.5) * ZONE_DEG;
        double shrink = Math.cos(Math.toRadians(middle));
        if (shrink < ZONE_DEG / 360.0) {
            return 360.0;
        }
        return Math.min(360.0, ZONE_DEG / shrink);
    }

    // ---------------------------------------------------------------- testo

    /** «± 12 m, GPS, 1 min fa» per l'aspetto tecnico: mai le coordinate. */
    String describe(long now, Lang lang) {
        String from = lang.pick("rete", "network");
        if (GPS.equals(source)) {
            from = "GPS";
        } else if (FUSED.equals(source)) {
            from = lang.pick("GPS e rete", "GPS and network");
        }
        String age = Times.ago(time, now, lang);
        return "± " + Math.round(accuracy) + " m, " + from + ", " + age;
    }
}
