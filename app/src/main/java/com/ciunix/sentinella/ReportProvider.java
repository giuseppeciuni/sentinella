package com.ciunix.sentinella;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Consegna il resoconto e le foto all'app che l'utente sceglie nel pannello di condivisione, e
 * solo a quella: Android dà il permesso per quel singolo file.
 * Esistono soltanto tre forme di indirizzo, "resoconti/controllo/nome.pdf",
 * "foto/controllo/file.jpg/nome.jpg" e "prove/prova-numero.zip"; tutto il resto, comprese le
 * risposte, non si può leggere.
 */
public class ReportProvider extends ContentProvider {

    static final String PDF_TYPE = "application/pdf";
    static final String PHOTO_TYPE = "image/jpeg";
    static final String TRIAL_TYPE = "application/zip";
    private static final String AUTHORITY = "com.ciunix.sentinella.resoconti";
    private static final String REPORTS = "resoconti";
    private static final String PHOTOS = "foto";
    private static final String TRIALS = "prove";

    /** Indirizzo di un PDF già pronto. */
    static Uri report(RoomCheck check) {
        return room(REPORTS, check).appendPath(check.fileName() + RoomStore.PDF).build();
    }

    /** Indirizzo di una foto originale; shownAs è il nome con cui la riceve l'altra app. */
    static Uri photo(RoomCheck check, String name, String shownAs) {
        return room(PHOTOS, check).appendPath(name).appendPath(shownAs).build();
    }

    /** Indirizzo di una prova di «Cerca un obiettivo», nella cache. */
    static Uri trial(File trial) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(TRIALS)
            .appendPath(trial.getName()).build();
    }

    private static Uri.Builder room(String kind, RoomCheck check) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(kind)
            .appendPath(String.valueOf(check.started));
    }

    /** Il file a cui porta un indirizzo, oppure null se non è fra quelli da consegnare. */
    private File locate(Uri uri) {
        List<String> path = uri.getPathSegments();
        if (path.size() == 2 && path.get(0).equals(TRIALS)
                && LensRecorder.isTrial(path.get(1))) {
            return inside(LensRecorder.folder(getContext()), path.get(1));
        }
        if (path.size() < 3 || !RoomStore.isRoom(path.get(1))) {
            return null;
        }
        String name = path.get(2);
        File folder;
        if (path.size() == 3 && path.get(0).equals(REPORTS) && isReport(name)) {
            folder = RoomStore.reports(getContext());
        } else if (path.size() == 4 && path.get(0).equals(PHOTOS) && RoomCheck.isPhoto(name)
                && RoomCheck.isPhoto(path.get(3))) {
            folder = RoomStore.rooms(getContext());
        } else {
            return null;
        }
        return inside(folder, path.get(1) + File.separator + name);
    }

    /** Il file relative dentro folder, se c'è davvero ed è proprio lì. */
    private static File inside(File folder, String relative) {
        try {
            // Un collegamento simbolico porterebbe altrove: il percorso vero deve essere questo
            String expected = folder.getCanonicalPath() + File.separator + relative;
            File file = new File(expected);
            if (file.isFile() && file.getCanonicalPath().equals(expected)) {
                return file;
            }
        } catch (IOException ignored) {
            // Percorso illeggibile: come se non ci fosse
        }
        return null;
    }

    private static boolean isReport(String name) {
        return name.matches("[A-Za-z0-9][A-Za-z0-9-]{0,99}\\.pdf");
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = locate(uri);
        if (file == null || !mode.equals("r")) {
            throw new FileNotFoundException("Non disponibile");
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /** Risponde solo su nome e dimensione, nell'ordine in cui l'altra app li ha chiesti. */
    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] values, String order) {
        File file = locate(uri);
        if (file == null) {
            return null;
        }
        String[] wanted = columns;
        if (wanted == null) {
            wanted = new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        }
        List<String> names = new ArrayList<String>();
        List<Object> row = new ArrayList<Object>();
        for (String column : wanted) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) {
                names.add(column);
                row.add(uri.getLastPathSegment());
            } else if (OpenableColumns.SIZE.equals(column)) {
                names.add(column);
                row.add(file.length());
            }
        }
        MatrixCursor cursor = new MatrixCursor(names.toArray(new String[0]), 1);
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        File file = locate(uri);
        if (file == null) {
            return null;
        }
        if (file.getName().endsWith(RoomStore.PDF)) {
            return PDF_TYPE;
        }
        if (file.getName().endsWith(LensRecorder.ZIP)) {
            return TRIAL_TYPE;
        }
        return PHOTO_TYPE;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String where, String[] values) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        return 0;
    }
}
