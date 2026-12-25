package com.ciunix.sentinella;

import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;

/**
 * Riquadro «Accoppia» nella scheda di un apparecchio Bluetooth che non è un tracker; se è già
 * accoppiato, «Telecomando» e «Disaccoppia».
 * L'accoppiamento è quello di Android: la persona lo chiede, legge che cosa vuol dire, e Android
 * mostra la sua finestra e chiede i codici. L'app non vede e non scrive nessun codice, non riprova
 * da sola e non lo propone mai per un tracker.
 */
class Pairing {

    private static final String PREFIX = "ble:";
    /** Senza notizie per un minuto la finestra è stata ignorata, o l'apparecchio non risponde. */
    private static final long ANSWER_MS = 60000L;
    /** Per disaccoppiare non c'è nessuna finestra: Android risponde subito, o non risponde. */
    private static final long LEAVE_MS = 8000L;
    /**
     * Perché un accoppiamento è finito male. Non è nelle costanti pubbliche di Android ma c'è da
     * sempre: 4 l'apparecchio non risponde, 6 il tempo è scaduto. Gli altri sono dei rifiuti.
     */
    private static final String EXTRA_REASON = "android.bluetooth.device.extra.REASON";
    private static final int REASON_DOWN = 4;
    private static final int REASON_TIMEOUT = 6;

    /** A che punto è. Null prima di cominciare. */
    enum State {
        /** Android ha la sua finestra: la persona conferma o scrive il codice lì. */
        WAITING,
        PAIRED,
        ALREADY,
        REFUSED,
        SILENT,
        /** Adesso non si sente: non ho l'apparecchio con il tipo di indirizzo giusto. */
        UNHEARD,
        /** Android non ha cominciato: Bluetooth spento o occupato. */
        FAILED,
        /** Gli ho chiesto di dimenticarlo. */
        LEAVING,
        /** Non è più accoppiato. */
        FREE,
        /** Questo telefono non lascia disaccoppiare alle app: si fa nelle impostazioni. */
        STUCK
    }

    /** Il tentativo in corso in tutta l'app, oppure null. Solo dal thread grafico. */
    private static volatile Pairing current = null;

    private final MainActivity host;
    private final Ui ui;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String key = "";
    private Verdict.Finding finding = null;
    private State state = null;
    private LinearLayout box = null;
    private BluetoothDevice device = null;
    private boolean registered = false;

    /** Si accorge da sé quando la pagina cambia o l'app va in secondo piano. */
    private class Box extends LinearLayout {
        Box() {
            super(host);
            setOrientation(VERTICAL);
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            if (visibility != VISIBLE) {
                // Un ridisegno toglie il riquadro e lo rimette subito: lo saprò fra un attimo
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (box != null && box.getWindowVisibility() != VISIBLE) {
                            leave();
                        }
                    }
                });
            }
        }
    }

    private final BroadcastReceiver bonds = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            BluetoothDevice changed = deviceOf(intent);
            // Solo per questo apparecchio: gli altri accoppiamenti del telefono non mi riguardano
            if (current != Pairing.this || changed == null || device == null
                    || !device.getAddress().equals(changed.getAddress())) {
                return;
            }
            int bond = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE,
                BluetoothDevice.BOND_NONE);
            if (state == State.LEAVING) {
                if (bond == BluetoothDevice.BOND_NONE) {
                    finish(State.FREE);
                }
            } else if (bond == BluetoothDevice.BOND_BONDED) {
                finish(State.PAIRED);
            } else if (bond == BluetoothDevice.BOND_NONE) {
                int reason = intent.getIntExtra(EXTRA_REASON, 0);
                if (reason == REASON_DOWN || reason == REASON_TIMEOUT) {
                    finish(State.SILENT);
                } else {
                    finish(State.REFUSED);
                }
            }
        }
    };

    private final Runnable noAnswer = new Runnable() {
        @Override
        public void run() {
            if (current != Pairing.this) {
                return;
            }
            if (state != State.LEAVING) {
                finish(State.SILENT);
            } else if (isBonded()) {
                finish(State.STUCK);
            } else {
                // L'avviso di Android si è perso, ma il telefono non lo ricorda più
                finish(State.FREE);
            }
        }
    };

    Pairing(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    /** Vero mentre Android sta accoppiando un apparecchio chiesto da qui. */
    static boolean isBusy() {
        return current != null;
    }

    /** Da vero a falso la radio serve qui: chi ospita il riquadro può smettere di ascoltare. */
    void onBusy(boolean busy) {
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    // ---------------------------------------------------------------- pagina

    /** Aggiunge il riquadro alla pagina; ciò che era in corso continua. */
    void addTo(Verdict.Finding newFinding) {
        finding = newFinding;
        if (!finding.key.equals(key)) {
            leave();
            key = finding.key;
            state = null;
        }
        boolean paired = isPaired(state);
        if (isBonded()) {
            // Anche al ritorno dalla finestra di Android, se ha coperto la pagina: la risposta
            // allora non è arrivata qui, ma il telefono la sa
            if (!paired && state != State.WAITING && state != State.LEAVING) {
                state = State.ALREADY;
            }
            // L'accoppiamento chiesto da qui è riuscito anche se la risposta non è arrivata
            Attempts.Attempt last = Attempts.of(key);
            if (last != null && last.kind == Attempts.Kind.PAIR
                    && last.result != Attempts.Result.DONE) {
                Attempts.done(key, Attempts.Kind.PAIR);
            }
        } else if (paired) {
            // Tolto nelle impostazioni del telefono
            state = null;
        }
        box = new Box();
        host.root().addView(box, ui.below(0));
        draw();
    }

    /** Fine, qualunque cosa stesse succedendo. La finestra di Android resta alla persona. */
    void leave() {
        if (current == this) {
            stopWaiting();
            Attempts.stopped(key, Attempts.Kind.PAIR);
            state = null;
        }
    }

    /** Per il laboratorio e per chi ridisegna: mostra uno stato. */
    void show(State newState) {
        state = newState;
        record(key, newState);
        if (box != null) {
            draw();
        }
    }

    /** Lo dice agli elenchi; disaccoppiare non è un tentativo di collegarsi. */
    private static void record(String key, State state) {
        if (state == State.WAITING) {
            Attempts.trying(key, Attempts.Kind.PAIR);
        } else if (state == State.PAIRED || state == State.ALREADY) {
            Attempts.done(key, Attempts.Kind.PAIR);
        } else if (state == State.REFUSED) {
            Attempts.failed(key, Attempts.Kind.PAIR, Attempts.Why.REFUSED);
        } else if (state == State.SILENT) {
            Attempts.failed(key, Attempts.Kind.PAIR, Attempts.Why.NO_ANSWER);
        } else if (state == State.UNHEARD) {
            Attempts.failed(key, Attempts.Kind.PAIR, Attempts.Why.NOT_HEARD);
        } else if (state == State.FAILED) {
            Attempts.failed(key, Attempts.Kind.PAIR, Attempts.Why.RADIO);
        }
    }

    /** Vero se il telefono ha già questo apparecchio fra i suoi. */
    private boolean isBonded() {
        return Bonds.get(host, key) != null;
    }

    /** Gli stati in cui l'apparecchio è accoppiato, e si può comandare o disaccoppiare. */
    private static boolean isPaired(State state) {
        return state == State.PAIRED || state == State.ALREADY || state == State.STUCK;
    }

    // ---------------------------------------------------------------- accoppiamento

    private void ask() {
        String text = s(R.string.pair_confirm_text);
        if (finding.symbol.isCamera()) {
            text = s(R.string.pair_confirm_camera);
        }
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.pair_confirm_title, finding.name))
            .setMessage(text)
            .setPositiveButton(s(R.string.pair_button), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    start();
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null)
            .show();
    }

    /** Vero se si può cominciare: la pagina si vede, e nessun altro sta usando la radio. */
    private boolean mayStart() {
        return !isBusy() && !Ringer.isBusy() && !BleReader.isBusy() && box != null
            && box.getWindowVisibility() == View.VISIBLE;
    }

    /** Da qui ogni notizia di Android su questo apparecchio riguarda il tentativo. */
    private void begin(State first, long limitMs) {
        current = this;
        // Cercare mentre si accoppia riesce male: l'ascolto si ferma e riparte dopo
        onBusy(true);
        host.registerReceiver(bonds,
            new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED));
        registered = true;
        handler.postDelayed(noAnswer, limitMs);
        state = first;
        record(key, first);
        draw();
    }

    private void askToLeave() {
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.pair_unbond_title, finding.name))
            .setMessage(s(R.string.pair_unbond_text))
            .setPositiveButton(s(R.string.pair_unbond), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    unbond();
                }
            })
            .setNegativeButton(s(R.string.action_cancel), null)
            .show();
    }

    private void unbond() {
        if (!mayStart()) {
            return;
        }
        device = Bonds.get(host, key);
        if (device == null) {
            show(State.FREE);
            return;
        }
        try {
            begin(State.LEAVING, LEAVE_MS);
            if (!Bonds.remove(device)) {
                finish(State.STUCK);
            }
        } catch (RuntimeException error) {
            // Bluetooth spento o permesso tolto in questo momento
            finish(State.STUCK);
        }
    }

    private void start() {
        if (!mayStart()) {
            return;
        }
        if (!Inspector.isBluetoothOn(host)) {
            show(State.FAILED);
            return;
        }
        // L'apparecchio dell'ultimo annuncio: porta il tipo di indirizzo giusto
        device = host.signals().remote(key.substring(PREFIX.length()));
        if (device == null) {
            show(State.UNHEARD);
            return;
        }
        try {
            if (device.getBondState() == BluetoothDevice.BOND_BONDED) {
                show(State.ALREADY);
                return;
            }
            begin(State.WAITING, ANSWER_MS);
            if (!device.createBond()) {
                finish(State.FAILED);
            }
        } catch (RuntimeException error) {
            // Bluetooth spento o permesso tolto in questo momento
            finish(State.FAILED);
        }
    }

    private void finish(State last) {
        stopWaiting();
        show(last);
    }

    /** L'unica uscita da un tentativo: niente più notizie, la radio torna all'ascolto. */
    private void stopWaiting() {
        handler.removeCallbacks(noAnswer);
        if (registered) {
            registered = false;
            try {
                host.unregisterReceiver(bonds);
            } catch (IllegalArgumentException ignored) {
                // Già tolto
            }
        }
        if (current == this) {
            current = null;
            onBusy(false);
        }
    }

    @SuppressWarnings("deprecation")
    static BluetoothDevice deviceOf(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
        }
        return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
    }

    // ---------------------------------------------------------------- disegno

    private void draw() {
        box.removeAllViews();
        if (state == null) {
            box.addView(ui.button(R.drawable.ic_bluetooth, s(R.string.pair_button), Ui.BRAND_TINT,
                Ui.BRAND, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        ask();
                    }
                }), ui.below(10));
            return;
        }
        LinearLayout card = ui.card();
        int[] words = words();
        LinearLayout line = ui.line();
        int ink = Ui.WARN;
        int icon = R.drawable.ic_info;
        boolean waiting = state == State.WAITING || state == State.LEAVING;
        if (waiting) {
            ink = Ui.BRAND;
            icon = R.drawable.ic_bluetooth;
        } else if (state == State.PAIRED || state == State.ALREADY || state == State.FREE) {
            ink = Ui.BRAND;
            icon = R.drawable.ic_check;
        }
        line.addView(ui.badge(icon, ink, Ui.tintOf(ink), 46, ""));
        line.addView(ui.label(s(words[0]), 18, Ui.TEXT, true), ui.rest(12));
        card.addView(line);
        card.addView(ui.label(s(words[1]), 16, Ui.TEXT, false), ui.below(10));
        if (isPaired(state)) {
            addPaired(card);
        } else if (!waiting) {
            // Un altro tentativo solo se la persona lo chiede, e con la conferma di nuovo
            String again = s(R.string.action_retry);
            if (state == State.FREE) {
                again = s(R.string.pair_again);
            }
            card.addView(ui.secondary(R.drawable.ic_refresh, again, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    ask();
                }
            }), ui.below(14));
        }
        box.addView(card, ui.below(10));
    }

    /** Che cosa si può fare con un apparecchio accoppiato: comandarlo, o lasciarlo. */
    private void addPaired(LinearLayout card) {
        // Di ciò che è già segnato suo il telecomando sta nei riquadri della scheda
        if (RemotePages.suits(finding) && !finding.trusted) {
            card.addView(ui.primary(R.drawable.ic_remote, s(R.string.rem_title),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.askRemote(finding);
                    }
                }), ui.below(14));
        }
        if (state == State.STUCK) {
            card.addView(ui.secondary(R.drawable.ic_gear, s(R.string.pair_settings),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        openSettings();
                    }
                }), ui.below(10));
            return;
        }
        card.addView(ui.secondary(R.drawable.ic_unplug, s(R.string.pair_unbond),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    askToLeave();
                }
            }), ui.below(10));
    }

    private int[] words() {
        switch (state) {
            case WAITING:
                return new int[] {R.string.pair_waiting, R.string.pair_waiting_text};
            case PAIRED:
                return new int[] {R.string.pair_done, R.string.pair_done_text};
            case ALREADY:
                return new int[] {R.string.pair_already, R.string.pair_done_text};
            case REFUSED:
                return new int[] {R.string.pair_refused, R.string.pair_refused_text};
            case SILENT:
                return new int[] {R.string.pair_silent, R.string.pair_silent_text};
            case UNHEARD:
                return new int[] {R.string.pair_unheard, R.string.pair_unheard_text};
            case LEAVING:
                return new int[] {R.string.pair_unbonding, R.string.pair_unbonding_text};
            case FREE:
                return new int[] {R.string.pair_free, R.string.pair_free_text};
            case STUCK:
                return new int[] {R.string.pair_stuck, R.string.pair_stuck_text};
            default:
                return new int[] {R.string.pair_failed, R.string.pair_failed_text};
        }
    }

    private void openSettings() {
        try {
            host.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (RuntimeException error) {
            // Qualche telefono non ha questa pagina: resta la strada a mano
            host.toast(s(R.string.fix_open_phone_settings));
        }
    }
}
