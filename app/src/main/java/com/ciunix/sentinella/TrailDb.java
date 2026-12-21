package com.ciunix.sentinella;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Le posizioni salvate, in `databases/posizioni.db`: una riga per cosa, zona e giorno
 * (`points`) e un riassunto per cosa (`things`) già pronto per l'ordine dei primi 50, così le
 * pagine non leggono mai tutto. Le regole stanno in `Trail`. Per ora le coordinate sono in
 * chiaro nella memoria privata dell'app: cifratura e blocco con impronta li ha rimandati il
 * proprietario, e verranno insieme.
 */
final class TrailDb extends SQLiteOpenHelper {

    private static final String NAME = "posizioni.db";
    private static final int VERSION = 1;
    /** Una pulizia delle scadenze ogni tanto basta: si cancella per giorni, non per secondi. */
    private static final long PURGE_MS = 60L * 60L * 1000L;

    /** Chi ti segue dal più lontano, gli altri a pari merito: uguale in indice e domanda. */
    private static final String FAR_FIRST = "CASE WHEN rank = " + Trail.FOLLOWING
        + " THEN far ELSE 0 END";

    private static TrailDb shared = null;
    private long purgedAt = 0;

    /** Un riassunto per cosa, come lo mostrano le pagine. */
    static final class Thing {
        String key = "";
        int kind = Trail.DEVICE;
        String label = "";
        long first = 0;
        long last = 0;
        int zones = 0;
        double far = 0;
        int points = 0;
    }

    /** Una riga: dove era il telefono, la prima e l'ultima volta in quella zona e quel giorno. */
    static final class Point {
        double lat;
        double lon;
        float accuracy;
        String source = "";
        String zone = "";
        long first;
        long last;
        int count;
    }

    private TrailDb(Context context) {
        super(context.getApplicationContext(), NAME, null, VERSION);
    }

    static synchronized TrailDb get(Context context) {
        if (shared == null) {
            shared = new TrailDb(context);
        }
        return shared;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE points (id INTEGER PRIMARY KEY AUTOINCREMENT, key TEXT NOT NULL,"
            + " kind INTEGER NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL,"
            + " accuracy REAL NOT NULL, source TEXT NOT NULL, zone TEXT NOT NULL,"
            + " day INTEGER NOT NULL, first INTEGER NOT NULL, last INTEGER NOT NULL,"
            + " count INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX points_key ON points (key, day, zone)");
        db.execSQL("CREATE INDEX points_last ON points (kind, last)");
        db.execSQL("CREATE TABLE things (key TEXT PRIMARY KEY, kind INTEGER NOT NULL,"
            + " label TEXT NOT NULL, first INTEGER NOT NULL, last INTEGER NOT NULL,"
            + " zones INTEGER NOT NULL, far REAL NOT NULL, first_zone TEXT NOT NULL,"
            + " rank INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX things_order ON things (rank, last)");
    }

    /**
     * Indici per le pagine: senza, l'elenco e la scheda del Controllo rileggono e riordinano
     * tutta la tabella delle cose. Si creano all'apertura e non con una versione nuova: così
     * le versioni di prova che conoscono solo la 1 aprono ancora il database, e i dati restano
     * com'erano. L'espressione deve essere identica a quella di top().
     */
    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (db.isReadOnly()) {
            return;
        }
        try {
            db.execSQL("CREATE INDEX IF NOT EXISTS things_last ON things (last)");
            db.execSQL("CREATE INDEX IF NOT EXISTS things_list ON things (rank DESC, (" + FAR_FIRST
                + ") DESC, last DESC)");
        } catch (RuntimeException e) {
            // Senza indici le pagine sono solo più lente
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Prima versione: nulla da convertire
    }

    // ---------------------------------------------------------------- scrittura

    /**
     * Segna le cose sentite adesso, tutte con la stessa posizione del telefono, in una
     * transazione sola. Fuori dal thread grafico: chi chiama è un controllo o l'esecutore delle
     * posizioni.
     */
    synchronized void record(List<Trail.Sighting> sightings, Fix fix, long now, long[] keep) {
        if (fix == null || sightings.isEmpty()) {
            return;
        }
        String zone = fix.zone();
        long today = Trail.day(now, TimeZone.getDefault().getOffset(now));
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Trail.Sighting sighting : sightings) {
                note(db, sighting, fix, zone, today, now);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        if (now - purgedAt >= PURGE_MS || now < purgedAt) {
            purge(now, keep);
        }
    }

    private void note(SQLiteDatabase db, Trail.Sighting sighting, Fix fix, String zone,
                      long today, long now) {
        String[] key = {sighting.key};
        Cursor thing = db.rawQuery("SELECT kind, label, first_zone, far, zones FROM things"
            + " WHERE key = ?", key);
        boolean known = false;
        int kind = sighting.kind;
        String label = sighting.label;
        // Il primo posto conta solo se la lettura è precisa: con la rete sarebbe a chilometri
        String firstZone = "";
        if (fix.accuracy <= Trail.TRAVEL_ACCURACY_M) {
            firstZone = zone;
        }
        double far = 0;
        int zones = 0;
        try {
            if (thing.moveToFirst()) {
                known = true;
                kind = Math.max(kind, thing.getInt(0));
                if (label.isEmpty()) {
                    label = thing.getString(1);
                }
                firstZone = thing.getString(2);
                far = thing.getDouble(3);
                zones = thing.getInt(4);
            }
        } finally {
            thing.close();
        }
        long joined = joinable(db, sighting.key, kind, zone, today);
        if (joined >= 0) {
            ContentValues update = new ContentValues();
            update.put("last", now);
            db.update("points", update, "id = ?", new String[] {String.valueOf(joined)});
            db.execSQL("UPDATE points SET count = count + 1 WHERE id = ?",
                new Object[] {joined});
            if (fix.accuracy < accuracyOf(db, joined)) {
                ContentValues better = new ContentValues();
                better.put("lat", fix.lat);
                better.put("lon", fix.lon);
                better.put("accuracy", fix.accuracy);
                better.put("source", fix.source);
                db.update("points", better, "id = ?", new String[] {String.valueOf(joined)});
            }
        } else {
            boolean newZone = !hasZone(db, sighting.key, zone);
            ContentValues row = new ContentValues();
            row.put("key", sighting.key);
            row.put("kind", kind);
            row.put("lat", fix.lat);
            row.put("lon", fix.lon);
            row.put("accuracy", fix.accuracy);
            row.put("source", fix.source);
            row.put("zone", zone);
            row.put("day", today);
            row.put("first", now);
            row.put("last", now);
            row.put("count", 1);
            db.insert("points", null, row);
            if (newZone) {
                zones = zones + 1;
            }
            if (fix.accuracy <= Trail.TRAVEL_ACCURACY_M) {
                if (firstZone.isEmpty()) {
                    firstZone = zone;
                }
                far = Trail.farther(far, firstZone, zone);
            }
        }
        ContentValues summary = new ContentValues();
        summary.put("kind", kind);
        summary.put("label", label);
        summary.put("last", now);
        summary.put("zones", Math.max(1, zones));
        summary.put("far", far);
        summary.put("rank", Trail.rank(kind, far));
        summary.put("first_zone", firstZone);
        if (known) {
            db.update("things", summary, "key = ?", key);
        } else {
            summary.put("key", sighting.key);
            summary.put("first", now);
            db.insert("things", null, summary);
        }
    }

    /** L'id della riga a cui unire la lettura, o -1 se ne serve una nuova (vedi Trail.joins). */
    private long joinable(SQLiteDatabase db, String key, int kind, String zone, long today) {
        Cursor last = db.rawQuery("SELECT id, zone, day FROM points WHERE key = ?"
            + " ORDER BY last DESC LIMIT 1", new String[] {key});
        try {
            if (last.moveToFirst() && Trail.joins(kind, true, last.getString(1),
                last.getLong(2), zone, today)) {
                return last.getLong(0);
            }
        } finally {
            last.close();
        }
        Cursor same = db.rawQuery("SELECT id, zone, day FROM points WHERE key = ? AND day = ?"
            + " AND zone = ? LIMIT 1", new String[] {key, String.valueOf(today), zone});
        try {
            if (same.moveToFirst() && Trail.joins(kind, false, same.getString(1),
                same.getLong(2), zone, today)) {
                return same.getLong(0);
            }
        } finally {
            same.close();
        }
        return -1;
    }

    private static boolean hasZone(SQLiteDatabase db, String key, String zone) {
        Cursor cursor = db.rawQuery("SELECT 1 FROM points WHERE key = ? AND zone = ? LIMIT 1",
            new String[] {key, zone});
        try {
            return cursor.moveToFirst();
        } finally {
            cursor.close();
        }
    }

    private static float accuracyOf(SQLiteDatabase db, long id) {
        Cursor cursor = db.rawQuery("SELECT accuracy FROM points WHERE id = ?",
            new String[] {String.valueOf(id)});
        try {
            if (cursor.moveToFirst()) {
                return cursor.getFloat(0);
            }
            return Float.MAX_VALUE;
        } finally {
            cursor.close();
        }
    }

    // ---------------------------------------------------------------- scadenze

    /**
     * Toglie le righe scadute per tipo (keep[kind], mai oltre un anno), poi le più vecchie oltre
     * il tetto, e rifà il riassunto delle cose toccate: senza, un tracker resterebbe «a 14 km»
     * dopo che le righe lontane sono scadute.
     */
    synchronized void purge(long now, long[] keep) {
        purgedAt = now;
        SQLiteDatabase db = getWritableDatabase();
        Set<String> touched = new HashSet<String>();
        db.beginTransaction();
        try {
            for (int kind = Trail.DEVICE; kind <= Trail.TRACKER; kind++) {
                long limit = now - Trail.keep(keepOf(keep, kind));
                String[] args = {String.valueOf(kind), String.valueOf(limit)};
                collect(db, "SELECT DISTINCT key FROM points WHERE kind = ? AND last < ?",
                    args, touched);
                db.delete("points", "kind = ? AND last < ?", args);
            }
            long extra = count(db, "SELECT COUNT(*) FROM points") - Trail.MAX_POINTS;
            if (extra > 0) {
                String oldest = "SELECT id FROM points ORDER BY kind ASC, last ASC LIMIT "
                    + extra;
                collect(db, "SELECT DISTINCT key FROM points WHERE id IN (" + oldest + ")",
                    new String[0], touched);
                db.execSQL("DELETE FROM points WHERE id IN (" + oldest + ")");
            }
            for (String key : touched) {
                resummarize(db, key);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private static long keepOf(long[] keep, int kind) {
        if (keep == null || kind >= keep.length) {
            return Trail.KEEP_MAX;
        }
        return keep[kind];
    }

    /** Rifà il riassunto di una cosa dalle righe rimaste, o lo toglie se non ne restano. */
    private static void resummarize(SQLiteDatabase db, String key) {
        String[] args = {key};
        List<String> zones = new ArrayList<String>();
        List<String> precise = new ArrayList<String>();
        long first = 0;
        long last = 0;
        Cursor rows = db.rawQuery("SELECT zone, first, last, accuracy FROM points WHERE key = ?"
            + " ORDER BY first ASC", args);
        try {
            while (rows.moveToNext()) {
                if (!zones.contains(rows.getString(0))) {
                    zones.add(rows.getString(0));
                }
                if (rows.getFloat(3) <= Trail.TRAVEL_ACCURACY_M
                    && !precise.contains(rows.getString(0))) {
                    precise.add(rows.getString(0));
                }
                if (first == 0) {
                    first = rows.getLong(1);
                }
                last = Math.max(last, rows.getLong(2));
            }
        } finally {
            rows.close();
        }
        if (zones.isEmpty()) {
            db.delete("things", "key = ?", args);
            return;
        }
        int kind = (int) count(db, "SELECT kind FROM things WHERE key = ?", args);
        double far = 0;
        String firstZone = "";
        if (!precise.isEmpty()) {
            firstZone = precise.get(0);
        }
        for (String zone : precise) {
            far = Trail.farther(far, firstZone, zone);
        }
        ContentValues summary = new ContentValues();
        summary.put("first", first);
        summary.put("last", last);
        summary.put("zones", zones.size());
        summary.put("first_zone", firstZone);
        summary.put("far", far);
        summary.put("rank", Trail.rank(kind, far));
        db.update("things", summary, "key = ?", args);
    }

    // ---------------------------------------------------------------- lettura

    /**
     * Una pagina di cose nell'ordine deciso dal proprietario: i tracker che si sono spostati con
     * la persona (dal più lontano), poi gli altri tracker, le cose da verificare, le reti, il
     * resto; a pari peso il più recente.
     */
    synchronized List<Thing> top(int offset, int limit) {
        List<Thing> out = new ArrayList<Thing>();
        Cursor cursor = getReadableDatabase().rawQuery("SELECT t.key, t.kind, t.label,"
            + " t.first, t.last, t.zones, t.far,"
            + " (SELECT COUNT(*) FROM points p WHERE p.key = t.key) FROM things t"
            + " ORDER BY t.rank DESC, (" + FAR_FIRST + ") DESC, t.last DESC LIMIT ? OFFSET ?",
            new String[] {String.valueOf(Math.max(0, limit)),
                String.valueOf(Math.max(0, offset))});
        try {
            while (cursor.moveToNext()) {
                Thing thing = new Thing();
                thing.key = cursor.getString(0);
                thing.kind = cursor.getInt(1);
                thing.label = cursor.getString(2);
                thing.first = cursor.getLong(3);
                thing.last = cursor.getLong(4);
                thing.zones = cursor.getInt(5);
                thing.far = cursor.getDouble(6);
                thing.points = cursor.getInt(7);
                out.add(thing);
            }
        } finally {
            cursor.close();
        }
        return out;
    }

    /** Le righe di una cosa, dalla più recente, al massimo limit. */
    synchronized List<Point> points(String key, int limit) {
        List<Point> out = new ArrayList<Point>();
        Cursor cursor = getReadableDatabase().rawQuery("SELECT lat, lon, accuracy, source,"
            + " zone, first, last, count FROM points WHERE key = ? ORDER BY last DESC LIMIT ?",
            new String[] {key, String.valueOf(Math.max(0, limit))});
        try {
            while (cursor.moveToNext()) {
                Point point = new Point();
                point.lat = cursor.getDouble(0);
                point.lon = cursor.getDouble(1);
                point.accuracy = cursor.getFloat(2);
                point.source = cursor.getString(3);
                point.zone = cursor.getString(4);
                point.first = cursor.getLong(5);
                point.last = cursor.getLong(6);
                point.count = cursor.getInt(7);
                out.add(point);
            }
        } finally {
            cursor.close();
        }
        return out;
    }

    /**
     * Quanto si è spostata ciascuna delle cose chieste, per l'esito: solo quelle che ci sono, al
     * massimo 500 per domanda (il limite di SQLite sui parametri è più alto, ma basta così).
     */
    synchronized Map<String, Trail.Travel> travels(Collection<String> keys) {
        Map<String, Trail.Travel> out = new HashMap<String, Trail.Travel>();
        List<String> asked = new ArrayList<String>();
        for (String key : keys) {
            if (asked.size() < 500) {
                asked.add(key);
            }
        }
        if (asked.isEmpty()) {
            return out;
        }
        StringBuilder marks = new StringBuilder();
        for (int i = 0; i < asked.size(); i++) {
            if (i > 0) {
                marks.append(',');
            }
            marks.append('?');
        }
        Cursor cursor = getReadableDatabase().rawQuery("SELECT key, far, zones, first, last"
            + " FROM things WHERE key IN (" + marks + ")", asked.toArray(new String[0]));
        try {
            while (cursor.moveToNext()) {
                Trail.Travel travel = new Trail.Travel();
                travel.far = cursor.getDouble(1);
                travel.zones = cursor.getInt(2);
                travel.first = cursor.getLong(3);
                travel.last = cursor.getLong(4);
                out.put(cursor.getString(0), travel);
            }
        } finally {
            cursor.close();
        }
        return out;
    }

    /** L'ora dell'ultima posizione segnata, o 0 se non ce ne sono. */
    synchronized long latest() {
        return count(getReadableDatabase(), "SELECT IFNULL(MAX(last), 0) FROM things");
    }

    /** Quante cose ci sono. */
    synchronized int things() {
        return (int) count(getReadableDatabase(), "SELECT COUNT(*) FROM things", new String[0]);
    }

    /** Toglie tutto; la lettura in memoria di Positions la toglie chi chiama. */
    synchronized void clear() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("points", null, null);
        db.delete("things", null, null);
    }

    private static long count(SQLiteDatabase db, String sql) {
        return count(db, sql, new String[0]);
    }

    private static long count(SQLiteDatabase db, String sql, String[] args) {
        Cursor cursor = db.rawQuery(sql, args);
        try {
            if (cursor.moveToFirst()) {
                return cursor.getLong(0);
            }
            return 0;
        } finally {
            cursor.close();
        }
    }

    private static void collect(SQLiteDatabase db, String sql, String[] args, Set<String> out) {
        Cursor cursor = db.rawQuery(sql, args);
        try {
            while (cursor.moveToNext()) {
                out.add(cursor.getString(0));
            }
        } finally {
            cursor.close();
        }
    }
}
