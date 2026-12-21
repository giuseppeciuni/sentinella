package com.ciunix.sentinella;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Chiede ad Android dove è il telefono, con il suo `LocationManager`: niente librerie di Google.
 * Una lettura per volta e solo quando serve (un controllo, l'ascolto): mai il GPS sempre acceso.
 * Tiene l'ultima lettura buona, che `Fix` trasforma in distanza e zona.
 */
final class Positions {

    /** Quanto aspetto una lettura nuova: al chiuso il GPS può non rispondere mai. */
    static final long WAIT_MS = 20000L;
    /** Una lettura più vecchia di così non dice più dove sono adesso. */
    static final long FRESH_MS = 5L * 60L * 1000L;
    /** Due richieste così vicine sono la stessa: l'ascolto chiama una volta al secondo. */
    private static final long AGAIN_MS = 60000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();
    private static Fix best = null;
    private static long askedAt = 0;

    private Positions() {
    }

    /**
     * L'ultima posizione buona non più vecchia di FRESH_MS, o null. Guarda anche quelle che
     * Android ricorda per sé, così una lettura fatta da un'altra app vale anche qui.
     */
    static Fix current(Context context) {
        long now = System.currentTimeMillis();
        Fix known = lastKnown(context.getApplicationContext());
        synchronized (LOCK) {
            best = Fix.better(best, known);
            if (best != null && best.freshAt(now, FRESH_MS)) {
                return best;
            }
            return null;
        }
    }

    /**
     * Chiede una lettura nuova, senza aspettarla: arriva sul thread grafico entro WAIT_MS, se
     * arriva. Senza permesso o con la posizione spenta non fa nulla.
     */
    static void refresh(Context context) {
        final Context app = context.getApplicationContext();
        if (!Inspector.hasLocationPermission(app) || !Inspector.isLocationOn(app)) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (LOCK) {
            if (now - askedAt < AGAIN_MS && now >= askedAt) {
                return;
            }
            askedAt = now;
        }
        final LocationManager manager = manager(app);
        if (manager == null) {
            return;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (String provider : providers(manager)) {
                    ask(manager, provider);
                }
            }
        });
    }

    /** Toglie ciò che ricordo: dopo «Cancella le posizioni» non deve riapparire nulla. */
    static void forget() {
        synchronized (LOCK) {
            best = null;
            askedAt = 0;
        }
    }

    // ---------------------------------------------------------------- Android

    private static LocationManager manager(Context app) {
        return (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
    }

    /** GPS e rete, se accesi; la fusione dei due solo da Android 12, che la offre a tutti. */
    private static String[] providers(LocationManager manager) {
        String[] all = {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER};
        if (Build.VERSION.SDK_INT >= 31) {
            all = new String[] {LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER};
        }
        List<String> on = new ArrayList<String>();
        for (String provider : all) {
            try {
                if (manager.isProviderEnabled(provider)) {
                    on.add(provider);
                }
            } catch (RuntimeException e) {
                // Un fornitore che il telefono non ha: si salta
            }
        }
        return on.toArray(new String[0]);
    }

    private static Fix lastKnown(Context app) {
        if (!Inspector.hasLocationPermission(app)) {
            return null;
        }
        LocationManager manager = manager(app);
        if (manager == null) {
            return null;
        }
        Fix found = null;
        for (String provider : providers(manager)) {
            try {
                found = Fix.better(found, fixOf(manager.getLastKnownLocation(provider)));
            } catch (SecurityException e) {
                // Il permesso è stato tolto mentre leggevo
                return found;
            } catch (RuntimeException e) {
                // Certi telefoni danno errore per un fornitore spento a metà: gli altri bastano
            }
        }
        return found;
    }

    private static void ask(final LocationManager manager, String provider) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                askNow(manager, provider);
            } else {
                askOld(manager, provider);
            }
        } catch (SecurityException e) {
            // Il permesso è stato tolto: nessuna lettura
        } catch (RuntimeException e) {
            // Un fornitore che sparisce fra il controllo e la richiesta
        }
    }

    /** Da Android 11: una lettura sola, che si annulla da sé dopo WAIT_MS. */
    private static void askNow(LocationManager manager, String provider) {
        final CancellationSignal stop = new CancellationSignal();
        Executor main = new Executor() {
            @Override
            public void execute(Runnable task) {
                MAIN.post(task);
            }
        };
        manager.getCurrentLocation(provider, stop, main, new Consumer<Location>() {
            @Override
            public void accept(Location location) {
                take(location);
            }
        });
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                stop.cancel();
            }
        }, WAIT_MS);
    }

    /** Prima di Android 11 la lettura sola si chiede così; la tolgo io se non arriva. */
    @SuppressWarnings("deprecation")
    private static void askOld(final LocationManager manager, String provider) {
        final LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                take(location);
                manager.removeUpdates(this);
            }

            @Override
            public void onStatusChanged(String name, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String name) {
            }

            @Override
            public void onProviderDisabled(String name) {
            }
        };
        manager.requestSingleUpdate(provider, listener, Looper.getMainLooper());
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                manager.removeUpdates(listener);
            }
        }, WAIT_MS);
    }

    private static void take(Location location) {
        Fix fix = fixOf(location);
        if (fix == null) {
            return;
        }
        synchronized (LOCK) {
            best = Fix.better(best, fix);
        }
    }

    /** Da Location a Fix; null se Android non sa la precisione o i numeri non reggono. */
    private static Fix fixOf(Location location) {
        if (location == null || !location.hasAccuracy()) {
            return null;
        }
        return Fix.of(location.getLatitude(), location.getLongitude(), location.getAccuracy(),
            location.getTime(), location.getProvider());
    }
}
