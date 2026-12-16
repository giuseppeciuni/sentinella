package com.ciunix.sentinella;

import android.content.Context;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * I controlli guidati nella memoria privata dell'app: una cartella per ognuno, che contiene il
 * file delle risposte e le foto originali. Nulla finisce nella galleria. I PDF pronti stanno
 * nella memoria temporanea, divisi allo stesso modo: chi elimina un controllo elimina tutto.
 */
class RoomStore {

    static final String PDF = ".pdf";
    private static final String DATA = "controllo.txt";

    private final Context context;

    RoomStore(Context context) {
        this.context = context;
    }

    // ---------------------------------------------------------------- cartelle

    static File rooms(Context context) {
        return new File(context.getFilesDir(), "stanze");
    }

    static File reports(Context context) {
        return new File(context.getCacheDir(), "resoconti");
    }

    /** Vero per il nome della cartella di un controllo: il momento in cui è cominciato. */
    static boolean isRoom(String name) {
        return name.matches("[0-9]{1,18}");
    }

    File folder(RoomCheck check) {
        return new File(rooms(context), String.valueOf(check.started));
    }

    /** Dove vanno le foto scattate quando non c'è un controllo in corso. */
    File loose() {
        return new File(rooms(context), "sciolte");
    }

    File photo(RoomCheck check, String name) {
        return new File(folder(check), name);
    }

    /** Il PDF di un controllo, che può non esistere ancora. */
    File report(RoomCheck check) {
        return new File(new File(reports(context), String.valueOf(check.started)),
            check.fileName() + PDF);
    }

    // ---------------------------------------------------------------- controlli

    /** Tutti i controlli, dal più recente. */
    List<RoomCheck> all() {
        List<Long> times = new ArrayList<Long>();
        String[] names = rooms(context).list();
        if (names != null) {
            for (String name : names) {
                if (isRoom(name)) {
                    times.add(Long.parseLong(name));
                }
            }
        }
        Collections.sort(times, Collections.reverseOrder());
        List<RoomCheck> checks = new ArrayList<RoomCheck>();
        for (long started : times) {
            RoomCheck check = read(started);
            if (check != null) {
                checks.add(check);
            }
        }
        return checks;
    }

    /** Il controllo in corso, oppure null. */
    RoomCheck current() {
        for (RoomCheck check : all()) {
            if (check.finished == 0) {
                return check;
            }
        }
        return null;
    }

    /** Il controllo cominciato in quel momento, oppure null se non c'è. */
    RoomCheck read(long started) {
        File folder = new File(rooms(context), String.valueOf(started));
        String text = "";
        try {
            text = new String(new AtomicFile(new File(folder, DATA)).readFully(),
                StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // File perduto: se restano le foto, il controllo si riapre con quelle
        }
        if (text.isEmpty() && photosIn(folder).isEmpty()) {
            return null;
        }
        return RoomCheck.parse(started, text);
    }

    /** Salva un controllo. Falso se la memoria è piena: allora resta il file di prima, intero. */
    boolean save(RoomCheck check) {
        folder(check).mkdirs();
        AtomicFile file = new AtomicFile(new File(folder(check), DATA));
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(check.serialize().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
            return true;
        } catch (IOException error) {
            if (out != null) {
                file.failWrite(out);
            }
            return false;
        }
    }

    /** Elimina risposte, foto e PDF. */
    void delete(RoomCheck check) {
        erase(folder(check));
        erase(report(check).getParentFile());
    }

    private static void erase(File folder) {
        File[] files = folder.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        folder.delete();
    }

    // ---------------------------------------------------------------- foto

    /** Nomi delle foto in una cartella, dalla più vecchia: il nome contiene l'ora dello scatto. */
    static List<String> photosIn(File folder) {
        List<String> photos = new ArrayList<String>();
        String[] names = folder.list();
        if (names != null) {
            Arrays.sort(names);
            for (String name : names) {
                if (RoomCheck.isPhoto(name)) {
                    photos.add(name);
                }
            }
        }
        return photos;
    }

    /** Il file di una foto di questo controllo, portato qui se era fra le sciolte; o null. */
    File claim(RoomCheck check, String name) {
        if (!RoomCheck.isPhoto(name)) {
            return null;
        }
        File here = photo(check, name);
        File loose = new File(loose(), name);
        if (!here.isFile() && loose.isFile()) {
            folder(check).mkdirs();
            loose.renameTo(here);
        }
        if (here.isFile()) {
            return here;
        }
        return null;
    }
}
