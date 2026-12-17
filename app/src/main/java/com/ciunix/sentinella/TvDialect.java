package com.ciunix.sentinella;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Ciò che hanno in comune i modi di comandare una TV che restano collegati: le linee aperte, da
 * chiudere tutte insieme, e come si dice il volume.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
abstract class TvDialect extends Dialect {

    private final List<TvLine> lines = new ArrayList<TvLine>();
    private boolean closed = false;

    TvDialect(Target target) {
        super(target);
    }

    /** Apre una linea e la tiene fra quelle da chiudere. Dopo close() non se ne aprono più. */
    final void connect(TvLine line, int timeoutMs) throws IOException {
        synchronized (lines) {
            if (closed) {
                throw new IOException("Telecomando chiuso");
            }
            lines.add(line);
        }
        line.open(timeoutMs);
    }

    /** Chiude le linee di adesso: ci si può ricollegare. */
    final void drop() {
        synchronized (lines) {
            for (TvLine line : lines) {
                line.close();
            }
            lines.clear();
        }
    }

    /** Per sempre, anche se un altro thread si sta collegando in questo momento. */
    @Override
    final void close() {
        synchronized (lines) {
            closed = true;
        }
        drop();
    }

    /** Il volume a parole, vuoto se la TV non l'ha detto o ha detto un numero senza senso. */
    static String volume(Lang lang, double level, boolean muted) {
        if (muted) {
            return lang.pick("Audio spento", "Muted");
        }
        if (level < 0 || level > 100) {
            return "";
        }
        return "Volume " + Math.round(level);
    }
}
