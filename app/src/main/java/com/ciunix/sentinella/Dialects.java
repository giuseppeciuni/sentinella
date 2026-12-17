package com.ciunix.sentinella;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Tutti i modi di comandare un apparecchio della rete, e la ricerca di quelli che parla. Prima i
 * modi della sua marca, che hanno più tasti, poi gli standard comuni.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Dialects {

    /** Un modo trovato. number: con cui ritrovarlo, perché dopo close() non si riapre. */
    static class Found {
        final int number;
        Dialect dialect;

        Found(int number, Dialect dialect) {
            this.number = number;
            this.dialect = dialect;
        }
    }

    /** Quante domande insieme: di più, e certi apparecchi economici si bloccano. */
    private static final int TOGETHER = 4;
    /** Tutta la ricerca. Ogni modo si dà da sé al massimo tre secondi. */
    private static final long WHOLE_MS = 12000L;
    private static final int COUNT = 4;

    private Dialects() {
    }

    /** Un modo solo; null se l'apparecchio non lo parla. */
    static Dialect find(int number, Dialect.Target target) throws IOException {
        switch (number) {
            case 0:
                return SamsungTv.find(target);
            case 1:
                return LgTv.find(target);
            case 2:
                return AndroidTv.find(target);
            case 3:
                return Cast.find(target);
            default:
                return null;
        }
    }

    /** I modi che l'apparecchio parla, dal più ricco; vuoto se nessuno. Domande di sola lettura. */
    static List<Found> find(final Dialect.Target target) {
        ExecutorService askers = Executors.newFixedThreadPool(TOGETHER);
        List<Future<Dialect>> answers = new ArrayList<Future<Dialect>>();
        for (int index = 0; index < COUNT; index++) {
            final int number = index;
            answers.add(askers.submit(new Callable<Dialect>() {
                @Override
                public Dialect call() throws IOException {
                    return find(number, target);
                }
            }));
        }
        askers.shutdown();
        List<Found> found = new ArrayList<Found>();
        long end = System.nanoTime() + WHOLE_MS * 1000000L;
        for (int index = 0; index < answers.size(); index++) {
            Future<Dialect> answer = answers.get(index);
            try {
                Dialect dialect = answer.get(Math.max(0, end - System.nanoTime()),
                    TimeUnit.NANOSECONDS);
                if (dialect != null) {
                    found.add(new Found(index, dialect));
                }
            } catch (ExecutionException silent) {
                // Non parla questo modo, o ha risposto qualcosa di rotto: si guarda il prossimo
            } catch (TimeoutException slow) {
                answer.cancel(true);
            } catch (InterruptedException stopped) {
                askers.shutdownNow();
                return found;
            }
        }
        return found;
    }
}
