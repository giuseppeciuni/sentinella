package com.ciunix.sentinella;

import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Set;
import java.util.concurrent.Executor;

/**
 * «Tastiera e mouse»: il telefono si presenta come tastiera e mouse Bluetooth a un computer, una
 * TV o un tablet della persona. Si registra solo mentre la pagina è aperta e si cancella appena
 * la si lascia: il telefono non deve restare una tastiera di nascosto. Da Android 9
 * (`BluetoothHidDevice`); prima la pagina dice che non si può. Chiesto dal proprietario
 * (dicembre 2026).
 */
final class HidPages {

    private static final String KEY_HOST = "hid_host";
    private static final String KEY_LAYOUT = "hid_layout";
    /** Al massimo un movimento del mouse ogni tanto: il canale Bluetooth non regge di più. */
    private static final long MOUSE_MS = 20L;
    /** Fra tasto giù e tasto su, e fra un tasto e l'altro: certi computer perdono i più veloci. */
    private static final long KEY_MS = 12L;
    /** Quanto si aspetta il servizio di Android prima di dire che il telefono non lo ha. */
    private static final long SILENCE_MS = 4000L;
    /** Un tocco breve e fermo sul riquadro è un clic. */
    private static final long TAP_MS = 250L;

    private enum State {
        OFF, WAITING, CONNECTING, CONNECTED, LOST, BUSY, MISSING
    }

    private final MainActivity host;
    private final Ui ui;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Profile profile = null;
    private State state = State.OFF;
    /** Vero dopo la prima registrazione riuscita: un no dopo vuol dire che Android l'ha tolta. */
    private boolean registered = false;
    /** L'apparecchio collegato adesso: lo legge anche il filo che scrive. */
    private volatile BluetoothDevice target = null;
    private String peerName = "";
    private volatile boolean typing = false;
    private String typedNote = "";
    private TextView typedView = null;
    private String draft = "";
    private float pendingX = 0;
    private float pendingY = 0;
    private float pendingWheel = 0;
    private boolean flushing = false;

    HidPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Dalla scheda di un accoppiato: la pagina si apre con lui già scelto. */
    void choose(String key) {
        Inspector.preferences(host).edit().putString(KEY_HOST, key).apply();
    }

    private String chosen() {
        return Inspector.preferences(host).getString(KEY_HOST, "");
    }

    private HidKeys.Layout layout() {
        String fallback = HidKeys.Layout.ITALIAN.name();
        if (ui.lang.isEnglish()) {
            fallback = HidKeys.Layout.US.name();
        }
        String saved = Inspector.preferences(host).getString(KEY_LAYOUT, fallback);
        if (HidKeys.Layout.US.name().equals(saved)) {
            return HidKeys.Layout.US;
        }
        return HidKeys.Layout.ITALIAN;
    }

    // ---------------------------------------------------------------- pagina

    void render() {
        typedView = null;
        if (Build.VERSION.SDK_INT < 28) {
            addSoft(s(R.string.hid_old), 16, 12);
            return;
        }
        if (!Inspector.isBluetoothOn(host)) {
            addSoft(s(R.string.hid_bt_off), 16, 12);
            return;
        }
        if (state == State.MISSING) {
            addSoft(s(R.string.hid_missing), 16, 12);
            return;
        }
        host.root().addView(ui.label(stateText(), 17, stateInk(), true), ui.below(12));
        if (state == State.BUSY) {
            return;
        }
        addSoft(s(R.string.hid_host_note), 14, 4);
        addDevices();
        if (state != State.CONNECTED) {
            addPairing();
        }
        addMouse();
        addKeyboard();
        addKeys();
    }

    private void addSoft(String text, int size, int top) {
        host.root().addView(ui.label(text, size, Ui.SOFT, false), ui.below(top));
    }

    private String stateText() {
        if (state == State.WAITING) {
            return s(R.string.hid_state_waiting);
        }
        if (state == State.CONNECTING) {
            return s(R.string.hid_state_connecting, peerName);
        }
        if (state == State.CONNECTED) {
            return s(R.string.hid_state_connected, peerName);
        }
        if (state == State.LOST) {
            return s(R.string.hid_state_lost, peerName);
        }
        if (state == State.BUSY) {
            return s(R.string.hid_state_busy);
        }
        return s(R.string.hid_state_off);
    }

    private int stateInk() {
        if (state == State.CONNECTED) {
            return Ui.ONLINE;
        }
        if (state == State.LOST || state == State.BUSY) {
            return Ui.ALERT;
        }
        return Ui.TEXT;
    }

    /** Gli accoppiati che possono ricevere una tastiera, e il pulsante per collegarsi. */
    private void addDevices() {
        host.addHeading(s(R.string.hid_device));
        String key = chosen();
        BluetoothDevice picked = null;
        Set<String> mine = Inspector.trustedKeys(host);
        int shown = 0;
        for (final BluetoothDevice device : Bonds.all(host)) {
            if (!HidKeys.mayHost(Bonds.classOf(device))) {
                continue;
            }
            final String deviceKey = Bonds.keyOf(device);
            final String name = nameOf(device);
            boolean on = deviceKey.equals(key);
            String status = s(R.string.hid_choose);
            int ink = Ui.NEUTRAL;
            int tint = Ui.NEUTRAL_TINT;
            if (on) {
                picked = device;
                status = s(R.string.hid_chosen);
                ink = Ui.BRAND;
                tint = Ui.BRAND_TINT;
            }
            final boolean trusted = mine.contains(deviceKey);
            host.root().addView(host.rows().row(
                ui.badge(R.drawable.ic_computer, ink, tint, 44, ""),
                host.rows().texts(name, status, device.getAddress()), name,
                name + ", " + status, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        pick(deviceKey, trusted);
                    }
                }, null), ui.below(8));
            shown = shown + 1;
        }
        if (shown == 0) {
            addSoft(s(R.string.hid_none), 15, 4);
        }
        if (profile == null) {
            return;
        }
        if (state == State.CONNECTED) {
            host.root().addView(ui.secondary(R.drawable.ic_unplug, s(R.string.hid_disconnect),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Profile link = profile;
                        BluetoothDevice device = target;
                        if (link != null && device != null) {
                            link.disconnect(device);
                        }
                    }
                }), ui.below(12));
        } else if (picked != null && (state == State.WAITING || state == State.LOST)) {
            final BluetoothDevice device = picked;
            host.root().addView(ui.primary(R.drawable.ic_plug,
                s(R.string.hid_connect, nameOf(device)), new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Profile link = profile;
                        if (link != null && link.connect(device)) {
                            peerName = nameOf(device);
                            changed(State.CONNECTING);
                        }
                    }
                }), ui.below(12));
        }
    }

    /** Chi non è segnato come suo passa dalla stessa domanda del Telecomando. */
    private void pick(final String key, boolean trusted) {
        if (trusted) {
            choose(key);
            host.render();
            return;
        }
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.rem_mine_title))
            .setMessage(s(R.string.hid_mine_text))
            .setPositiveButton(s(R.string.rem_mine_yes), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    Inspector.setTrusted(host, key, true);
                    choose(key);
                    host.render();
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null)
            .show();
    }

    private static String nameOf(BluetoothDevice device) {
        String name = null;
        try {
            name = device.getName();
        } catch (RuntimeException ignored) {
            // Permesso tolto in questo momento: resta l'indirizzo
            name = null;
        }
        if (name == null || name.trim().isEmpty()) {
            return device.getAddress();
        }
        return NetworkScanner.clean(name, 60);
    }

    /** Che cosa fare se il computer non conosce ancora il telefono come tastiera. */
    private void addPairing() {
        LinearLayout card = ui.card();
        card.setPadding(ui.dp(14), ui.dp(14), ui.dp(14), ui.dp(14));
        card.addView(ui.label(s(R.string.hid_pair_title), 16, Ui.TEXT, true));
        card.addView(ui.label(s(R.string.hid_pair_text), 15, Ui.SOFT, false), ui.below(6));
        card.addView(ui.secondary(R.drawable.ic_bluetooth, s(R.string.hid_visible),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    showSelf();
                }
            }), ui.below(12));
        host.root().addView(card, ui.below(14));
    }

    /** La richiesta di Android: la persona dice sì, e il telefono si fa vedere per due minuti. */
    private void showSelf() {
        try {
            Intent intent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            intent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
            host.startActivity(intent);
        } catch (RuntimeException e) {
            host.toast(s(R.string.hid_no_visible));
        }
    }

    private void addMouse() {
        host.addHeading(s(R.string.hid_mouse));
        host.root().addView(new Pad(host), new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(200)));
        addSoft(s(R.string.hid_pad), 14, 6);
        LinearLayout buttons = ui.line();
        buttons.addView(ui.secondary(0, s(R.string.hid_left), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                click(HidKeys.LEFT);
            }
        }), ui.rest(0));
        buttons.addView(ui.secondary(0, s(R.string.hid_right), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                click(HidKeys.RIGHT);
            }
        }), ui.rest(8));
        host.root().addView(buttons, ui.below(10));
    }

    private void addKeyboard() {
        host.addHeading(s(R.string.hid_keyboard));
        addSoft(s(R.string.hid_layout), 14, 0);
        final HidKeys.Layout[] layouts = HidKeys.Layout.values();
        String[] names = new String[layouts.length];
        int selected = 0;
        for (int index = 0; index < layouts.length; index++) {
            names[index] = HidKeys.nameOf(layouts[index], ui.lang);
            if (layouts[index] == layout()) {
                selected = index;
            }
        }
        host.root().addView(ui.segments(null, names, selected, false, new Ui.Choice() {
            @Override
            public void onChosen(int index) {
                Inspector.preferences(host).edit()
                    .putString(KEY_LAYOUT, layouts[index].name()).apply();
            }
        }), ui.below(6));
        EditText field = ui.field(s(R.string.hid_text_hint), draft);
        field.setSingleLine(false);
        field.setMinLines(2);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                draft = text.toString();
            }
        });
        host.root().addView(field, ui.below(8));
        host.root().addView(ui.primary(R.drawable.ic_computer, s(R.string.hid_type),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    type();
                }
            }), ui.below(10));
        typedView = ui.label(typedNote, 14, Ui.SOFT, false);
        typedView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.root().addView(typedView, ui.below(6));
    }

    /** I tasti che non sono lettere: Invio, Cancella, Tab, Esc e le frecce. */
    private void addKeys() {
        host.addHeading(s(R.string.hid_keys));
        int[] names = {R.string.hid_enter, R.string.hid_backspace, R.string.hid_tab,
            R.string.hid_esc, R.string.hid_arrow_left, R.string.hid_arrow_up,
            R.string.hid_arrow_down, R.string.hid_arrow_right};
        int[] keys = {HidKeys.ENTER, HidKeys.BACKSPACE, HidKeys.TAB, HidKeys.ESCAPE,
            HidKeys.ARROW_LEFT, HidKeys.ARROW_UP, HidKeys.ARROW_DOWN, HidKeys.ARROW_RIGHT};
        // Con i caratteri grandi quattro per riga andrebbero a capo a metà parola
        int columns = 4;
        if (ui.isCramped()) {
            columns = 2;
        }
        LinearLayout row = null;
        for (int index = 0; index < keys.length; index++) {
            if (index % columns == 0) {
                row = ui.line();
                host.root().addView(row, ui.below(8));
            }
            final int key = keys[index];
            View button = ui.chipButton(0, s(names[index]), Ui.BRAND_TINT, Ui.BRAND,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        press(key);
                    }
                });
            button.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
            int gap = 6;
            if (index % columns == 0) {
                gap = 0;
            }
            row.addView(button, ui.rest(gap));
        }
    }

    // ---------------------------------------------------------------- invio

    /** Manda un report dal thread grafico; se nulla è collegato lo dice. */
    private boolean sendNow(int id, byte[] report) {
        Profile link = profile;
        if (link == null || target == null) {
            host.toast(s(R.string.hid_not_connected));
            return false;
        }
        return link.send(id, report);
    }

    private void click(int button) {
        if (sendNow(HidKeys.MOUSE, HidKeys.mouse(button, 0, 0, 0))) {
            sendNow(HidKeys.MOUSE, HidKeys.mouse(0, 0, 0, 0));
        }
    }

    private void press(int key) {
        // Mentre il filo scrive un tasto in mezzo cambierebbe il testo
        if (typing) {
            return;
        }
        if (sendNow(HidKeys.KEYBOARD, HidKeys.keyDown(new HidKeys.Stroke(0, key)))) {
            sendNow(HidKeys.KEYBOARD, HidKeys.keyUp());
        }
    }

    /** Il testo parte su un filo suo, un tasto per volta, e si ferma se la pagina si chiude. */
    private void type() {
        if (typing) {
            return;
        }
        final Profile link = profile;
        if (link == null || target == null) {
            host.toast(s(R.string.hid_not_connected));
            return;
        }
        final HidKeys.Typed typed = HidKeys.type(draft, layout());
        typing = true;
        showTyped(s(R.string.hid_typing));
        new Thread(new Runnable() {
            @Override
            public void run() {
                int sent = 0;
                boolean broken = false;
                for (HidKeys.Stroke stroke : typed.strokes) {
                    if (!typing || !link.send(HidKeys.KEYBOARD, HidKeys.keyDown(stroke))) {
                        broken = true;
                        break;
                    }
                    pause(KEY_MS);
                    link.send(HidKeys.KEYBOARD, HidKeys.keyUp());
                    pause(KEY_MS);
                    sent = sent + 1;
                }
                final String note = typedText(typed, sent, broken);
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        typing = false;
                        showTyped(note);
                    }
                });
            }
        }, "sentinella-tastiera").start();
    }

    private String typedText(HidKeys.Typed typed, int sent, boolean broken) {
        StringBuilder note = new StringBuilder(s(R.string.hid_typed, sent));
        if (typed.skipped > 0) {
            note.append(' ').append(s(R.string.hid_skipped, typed.skipped));
        }
        if (typed.cut) {
            note.append(' ').append(s(R.string.hid_cut));
        }
        if (broken) {
            note.append(' ').append(s(R.string.hid_stopped));
        }
        return note.toString();
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void showTyped(String note) {
        typedNote = note;
        if (typedView != null) {
            typedView.setText(note);
        }
    }

    /** I movimenti si sommano e partono al più ogni MOUSE_MS, a pezzi di ±127. */
    private final Runnable flush = new Runnable() {
        @Override
        public void run() {
            int dx = HidKeys.clamp((int) pendingX);
            int dy = HidKeys.clamp((int) pendingY);
            int wheel = HidKeys.clamp((int) pendingWheel);
            pendingX = pendingX - dx;
            pendingY = pendingY - dy;
            pendingWheel = pendingWheel - wheel;
            Profile link = profile;
            if (link != null && target != null && (dx != 0 || dy != 0 || wheel != 0)) {
                link.send(HidKeys.MOUSE, HidKeys.mouse(0, dx, dy, wheel));
            }
            if (Math.abs(pendingX) >= 1 || Math.abs(pendingY) >= 1
                    || Math.abs(pendingWheel) >= 1) {
                handler.postDelayed(this, MOUSE_MS);
            } else {
                flushing = false;
            }
        }
    };

    private void moved(float dx, float dy, float wheel) {
        if (target == null) {
            return;
        }
        pendingX = pendingX + dx;
        pendingY = pendingY + dy;
        pendingWheel = pendingWheel + wheel;
        if (!flushing) {
            flushing = true;
            handler.postDelayed(flush, MOUSE_MS);
        }
    }

    // ---------------------------------------------------------------- registrazione

    /** Solo con la pagina in primo piano: Android stesso la toglie a un'app nascosta. */
    void start() {
        if (Build.VERSION.SDK_INT < 28 || profile != null || state == State.MISSING) {
            return;
        }
        BluetoothAdapter adapter = Inspector.bluetoothAdapter(host);
        if (adapter == null || !Inspector.isBluetoothOn(host)) {
            return;
        }
        // Prima di chiedere: certe versioni rispondono subito, dentro getProfileProxy
        Profile link = new Profile();
        profile = link;
        if (link.open(adapter)) {
            handler.postDelayed(silence, SILENCE_MS);
        } else {
            profile = null;
            // Detto subito: la pagina è già disegnata con lo stato di prima
            changed(State.MISSING);
        }
    }

    /** Chi non ha il profilo può dire sì a getProfileProxy e poi non rispondere mai. */
    private final Runnable silence = new Runnable() {
        @Override
        public void run() {
            Profile link = profile;
            if (link != null && link.hid == null && state == State.OFF) {
                changed(State.MISSING);
            }
        }
    };

    /** Appena si lascia la pagina, anche per un'altra app: il telefono non è più una tastiera. */
    void stop() {
        typing = false;
        handler.removeCallbacks(flush);
        handler.removeCallbacks(silence);
        flushing = false;
        pendingX = 0;
        pendingY = 0;
        pendingWheel = 0;
        Profile link = profile;
        profile = null;
        target = null;
        registered = false;
        if (state != State.MISSING) {
            state = State.OFF;
        }
        if (link != null) {
            link.close(Inspector.bluetoothAdapter(host));
        }
    }

    /**
     * Il disegno parte dopo: Android può rispondere dentro getProfileProxy, cioè mentre la pagina
     * si sta ancora disegnando.
     */
    private void changed(State next) {
        state = next;
        handler.post(redraw);
    }

    private final Runnable redraw = new Runnable() {
        @Override
        public void run() {
            if (MainActivity.PAGE_HID.equals(host.currentPage())) {
                host.render();
            }
        }
    };

    /**
     * Il collegamento con il servizio di Android, solo da Android 9: la classe si carica solo
     * lì. Le risposte di Android arrivano sul thread grafico.
     */
    private final class Profile {

        private volatile BluetoothHidDevice hid = null;
        private boolean wanted = true;

        private final Executor main = new Executor() {
            @Override
            public void execute(Runnable task) {
                handler.post(task);
            }
        };

        private final BluetoothProfile.ServiceListener listener =
            new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int which, BluetoothProfile proxy) {
                    if (!wanted || profile != Profile.this) {
                        // La pagina è stata lasciata mentre Android rispondeva
                        closeProxy(proxy);
                        return;
                    }
                    if (!(proxy instanceof BluetoothHidDevice)) {
                        closeProxy(proxy);
                        changed(State.MISSING);
                        return;
                    }
                    hid = (BluetoothHidDevice) proxy;
                    register();
                }

                @Override
                public void onServiceDisconnected(int which) {
                    hid = null;
                    if (profile == Profile.this) {
                        target = null;
                        changed(State.OFF);
                    }
                }
            };

        private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
            @Override
            public void onAppStatusChanged(BluetoothDevice plugged, boolean now) {
                if (profile != Profile.this) {
                    return;
                }
                if (now) {
                    registered = true;
                    if (state == State.OFF || state == State.BUSY) {
                        changed(State.WAITING);
                    }
                    return;
                }
                target = null;
                if (registered) {
                    changed(State.OFF);
                } else {
                    changed(State.BUSY);
                }
            }

            @Override
            public void onConnectionStateChanged(BluetoothDevice device, int now) {
                if (profile != Profile.this) {
                    return;
                }
                peerName = nameOf(device);
                if (now == BluetoothProfile.STATE_CONNECTED) {
                    target = device;
                    changed(State.CONNECTED);
                } else if (now == BluetoothProfile.STATE_CONNECTING) {
                    changed(State.CONNECTING);
                } else if (now == BluetoothProfile.STATE_DISCONNECTED) {
                    boolean was = state == State.CONNECTED || state == State.CONNECTING;
                    target = null;
                    typing = false;
                    if (was) {
                        changed(State.LOST);
                    }
                }
            }

            /** Certi computer chiedono lo stato appena collegati: tutto su, nulla premuto. */
            @Override
            public void onGetReport(BluetoothDevice device, byte type, byte id, int size) {
                BluetoothHidDevice proxy = hid;
                if (proxy == null) {
                    return;
                }
                try {
                    if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && id == HidKeys.KEYBOARD) {
                        proxy.replyReport(device, type, id, HidKeys.keyUp());
                    } else if (type == BluetoothHidDevice.REPORT_TYPE_INPUT
                            && id == HidKeys.MOUSE) {
                        proxy.replyReport(device, type, id, HidKeys.mouse(0, 0, 0, 0));
                    } else {
                        proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ);
                    }
                } catch (RuntimeException ignored) {
                    // Collegamento caduto mentre rispondevo: lo dice onConnectionStateChanged
                }
            }

            /** Il descrittore non ha report da ricevere: ogni richiesta di scrittura è un no. */
            @Override
            public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
                BluetoothHidDevice proxy = hid;
                if (proxy == null) {
                    return;
                }
                try {
                    proxy.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ);
                } catch (RuntimeException ignored) {
                    // Collegamento caduto mentre rispondevo
                }
            }
        };

        boolean open(BluetoothAdapter adapter) {
            try {
                return adapter.getProfileProxy(host, listener, BluetoothProfile.HID_DEVICE);
            } catch (RuntimeException e) {
                return false;
            }
        }

        private void register() {
            BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "Sentinella", s(R.string.hid_title), "Sentinella",
                BluetoothHidDevice.SUBCLASS1_COMBO, HidKeys.descriptor());
            boolean asked = false;
            try {
                asked = hid.registerApp(sdp, null, null, main, callback);
            } catch (RuntimeException e) {
                asked = false;
            }
            if (!asked) {
                changed(State.BUSY);
            }
        }

        boolean connect(BluetoothDevice device) {
            BluetoothHidDevice proxy = hid;
            try {
                return proxy != null && proxy.connect(device);
            } catch (RuntimeException e) {
                return false;
            }
        }

        void disconnect(BluetoothDevice device) {
            BluetoothHidDevice proxy = hid;
            try {
                if (proxy != null) {
                    proxy.disconnect(device);
                }
            } catch (RuntimeException ignored) {
                // Già caduto: lo dice onConnectionStateChanged
            }
        }

        /** Da qualunque thread: il filo che scrive passa di qui. */
        boolean send(int id, byte[] report) {
            BluetoothHidDevice proxy = hid;
            BluetoothDevice device = target;
            if (proxy == null || device == null) {
                return false;
            }
            try {
                return proxy.sendReport(device, id, report);
            } catch (RuntimeException e) {
                return false;
            }
        }

        void close(BluetoothAdapter adapter) {
            wanted = false;
            BluetoothHidDevice proxy = hid;
            hid = null;
            if (proxy == null) {
                return;
            }
            try {
                // unregisterApp scollega anche chi è collegato
                proxy.unregisterApp();
            } catch (RuntimeException ignored) {
                // Bluetooth spento nel frattempo: Android ha già tolto tutto
            }
            closeProxy(proxy);
        }

        private void closeProxy(BluetoothProfile proxy) {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(host);
            if (adapter == null) {
                return;
            }
            try {
                adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy);
            } catch (RuntimeException ignored) {
                // Bluetooth spento nel frattempo
            }
        }
    }

    // ---------------------------------------------------------------- riquadro

    /** Il riquadro dove il dito muove il puntatore: uno è il puntatore, due la rotella. */
    private final class Pad extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float lastX = 0;
        private float lastY = 0;
        private float downX = 0;
        private float downY = 0;
        private long downAt = 0;
        private boolean still = true;
        private boolean two = false;
        /** Dopo un dito in più o in meno il primo può essere un altro: si riparte senza salti. */
        private boolean fresh = false;

        Pad(Context context) {
            super(context);
            setContentDescription(s(R.string.hid_pad));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float radius = ui.dp(18);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.CARD);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(ui.dp(2));
            paint.setColor(Ui.LINE);
            float inset = ui.dp(1);
            canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset, radius,
                radius, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.BRAND_TINT);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, ui.dp(10), paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                // La pagina scorre: senza questo un dito che va in su la muoverebbe
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                if (target == null) {
                    host.toast(s(R.string.hid_not_connected));
                }
                downX = event.getX();
                downY = event.getY();
                downAt = event.getEventTime();
                still = true;
                two = false;
            } else if (action == MotionEvent.ACTION_POINTER_DOWN
                    || action == MotionEvent.ACTION_POINTER_UP) {
                two = true;
                fresh = true;
            } else if (action == MotionEvent.ACTION_MOVE && fresh) {
                fresh = false;
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = (event.getX() - lastX) / ui.dp(1);
                float dy = (event.getY() - lastY) / ui.dp(1);
                if (Math.abs(event.getX() - downX) > ui.dp(8)
                        || Math.abs(event.getY() - downY) > ui.dp(8)) {
                    still = false;
                }
                if (event.getPointerCount() > 1) {
                    moved(0, 0, -dy / 8f);
                } else {
                    moved(dx * 1.5f, dy * 1.5f, 0);
                }
            } else if (action == MotionEvent.ACTION_UP) {
                if (still && !two && target != null && event.getEventTime() - downAt < TAP_MS) {
                    click(HidKeys.LEFT);
                }
            }
            lastX = event.getX();
            lastY = event.getY();
            return true;
        }
    }
}
