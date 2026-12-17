package com.ciunix.sentinella;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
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
    private static final int COUNT = 10;
    /** Questi due bussano alla stessa porta 80: il secondo aspetta che il primo abbia finito. */
    private static final int DAIKIN = 3;
    private static final int WEB = 6;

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
            case DAIKIN:
                return Daikin.find(target);
            case 4:
                return Gree.find(target);
            case 5:
                return Echonet.find(target);
            case WEB:
                return WebRemote.find(target);
            case 7:
                // Dopo chi si riconosce da una risposta: questa si riconosce solo dalla porta
                return TclTv.find(target);
            case 8:
                return Renderer.find(target);
            case 9:
                // Per ultimo: di solito anche le TV con Android rispondono qui, con meno tasti
                return Cast.find(target);
            default:
                return null;
        }
    }

    /** I modi che l'apparecchio parla, dal più ricco; vuoto se nessuno. Domande di sola lettura. */
    static List<Found> find(final Dialect.Target target) {
        ExecutorService askers = Executors.newFixedThreadPool(TOGETHER);
        List<Future<Dialect>> answers = new ArrayList<Future<Dialect>>();
        // Una presa o una scheda da pochi euro serve una richiesta per volta: a due insieme non
        // risponde a nessuna, e non si riconosce
        final CountDownLatch free = new CountDownLatch(1);
        for (int index = 0; index < COUNT; index++) {
            final int number = index;
            answers.add(askers.submit(new Callable<Dialect>() {
                @Override
                public Dialect call() throws Exception {
                    if (number == WEB) {
                        free.await();
                    }
                    try {
                        return find(number, target);
                    } finally {
                        if (number == DAIKIN) {
                            free.countDown();
                        }
                    }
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
