package com.ciunix.sentinella;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.bluetooth.BluetoothDevice;
import android.content.DialogInterface;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Il telecomando di un apparecchio della persona, Bluetooth o della rete di casa: a che punto è il
 * collegamento, i tasti già pronti, i pulsanti fatti da lei. Un tocco manda un comando, e nulla
 * parte da solo. Il collegamento vive finché si guarda questa pagina o quella dei pulsanti
 * (ButtonPage), e si chiude appena le si lascia.
 */
class RemotePages {

    /** Tasti nell'ordine in cui si disegnano; null è un posto vuoto. Tre per riga. */
    private static final RemoteKey[][] LAYOUT = {
        {RemoteKey.POWER, RemoteKey.ON, RemoteKey.OFF},
        {RemoteKey.COOLER, RemoteKey.AUTO, RemoteKey.WARMER,
            RemoteKey.COOL, RemoteKey.HEAT, RemoteKey.DRY,
            RemoteKey.FAN_DOWN, RemoteKey.FAN, RemoteKey.FAN_UP},
        {null, RemoteKey.UP, null,
            RemoteKey.LEFT, RemoteKey.OK, RemoteKey.RIGHT,
            null, RemoteKey.DOWN, null,
            RemoteKey.BACK, RemoteKey.HOME, RemoteKey.MENU,
            RemoteKey.INPUT, null, null},
        {RemoteKey.VOLUME_DOWN, RemoteKey.MUTE, RemoteKey.VOLUME_UP,
            RemoteKey.CHANNEL_DOWN, null, RemoteKey.CHANNEL_UP},
        {RemoteKey.PREVIOUS, RemoteKey.PLAY_PAUSE, RemoteKey.NEXT,
            RemoteKey.PLAY, RemoteKey.PAUSE, RemoteKey.STOP,
            RemoteKey.REWIND, null, RemoteKey.FORWARD},
        {RemoteKey.DIGIT_1, RemoteKey.DIGIT_2, RemoteKey.DIGIT_3,
            RemoteKey.DIGIT_4, RemoteKey.DIGIT_5, RemoteKey.DIGIT_6,
            RemoteKey.DIGIT_7, RemoteKey.DIGIT_8, RemoteKey.DIGIT_9,
            null, RemoteKey.DIGIT_0, null}
    };
    private static final int PER_ROW = 3;
    /** Fra un passo e l'altro di una sequenza: una TV appena accesa non sente subito. */
    private static final long STEP_GAP_MS = 800L;
    /** I tasti della musica del telefono, per casse e cuffie che la stanno suonando. */
    private static final RemoteKey[] MUSIC = {RemoteKey.PREVIOUS, RemoteKey.PLAY_PAUSE,
        RemoteKey.NEXT, RemoteKey.VOLUME_DOWN, null, RemoteKey.VOLUME_UP};
    private static final int REQUEST_EXPORT = 20;
    private static final int REQUEST_IMPORT = 21;
    /** L'apparecchio del file scelto: al ritorno dai documenti la schermata può essere nuova. */
    private static final String KEY_FILE = "remote_file";
    /** Un file di pulsanti più grande non è un file di pulsanti: se ne legge al più tanto. */
    static final int MAX_FILE = 64 * 1024;
    /** Le scorciatoie sulla schermata Home: chi le apre, l'apparecchio, il pulsante, il segreto. */
    static final String ACTION_SHORTCUT = "com.ciunix.sentinella.REMOTE_BUTTON";
    static final String EXTRA_KEY = "remote_key";
    static final String EXTRA_BUTTON = "remote_button";
    static final String EXTRA_SECRET = "remote_secret";
    private static final String KEY_SECRET = "remote_secret";
    /** Quanto una scorciatoia aspetta che l'apparecchio sia pronto: dopo, chi l'ha toccata no. */
    static final long SHOT_MS = 20000L;

    private final MainActivity host;
    private final Ui ui;
    private final DevicePages devices;
    private ButtonPage editor = null;
    private String key = "";
    private RemoteLink link = null;
    /** Vero dopo «Prova con la porta seriale», per un apparecchio che ha anche quella. */
    private boolean serial = false;
    private List<RemoteButton> buttons = new ArrayList<RemoteButton>();
    /** Ultimo esito di un comando, vuoto se non c'è nulla da dire. */
    private String note = "";

    private LinearLayout statusBox = null;
    private LinearLayout keysBox = null;
    private LinearLayout ownBox = null;
    private TextView noteView = null;
    private String keysLook = "";
    private final Handler later = new Handler(Looper.getMainLooper());
    /** I passi della sequenza che sta partendo, null se non ce n'è. */
    private List<RemoteButton> running = null;
    private int runAt = 0;
    private String runName = "";
    private EditText codeField = null;
    /** Com'è andato l'ultimo file, scritto nella scheda «Altro»; vuoto se non c'è nulla. */
    private String fileNote = "";
    private final Handler files = new Handler(Looper.getMainLooper());
    /** Il pulsante di una scorciatoia appena toccata, null se non ce n'è; e quando. */
    private String shot = null;
    private long shotAt = 0;

    private final RemoteLink.Watcher watcher = new RemoteLink.Watcher() {
        @Override
        public void onState() {
            if (link != null) {
                record(key, link.state);
            }
            if (editor != null && MainActivity.PAGE_BUTTON.equals(host.currentPage())) {
                editor.onState();
            } else if (statusBox != null) {
                draw();
            }
            fireShot();
        }

        @Override
        public void onResult(RemoteLink.Result result, String words) {
            if (running != null) {
                stepDone(result, words);
            } else {
                say(wordsOf(result, words));
            }
        }

        @Override
        public void onHeard(byte[] value, boolean asked) {
            if (asked && editor != null) {
                editor.onValue(value);
            } else {
                say(s(R.string.rem_answer, textOf(value)));
            }
        }
    };

    RemotePages(MainActivity host, Ui ui, DevicePages devices) {
        this.host = host;
        this.ui = ui;
        this.devices = devices;
    }

    void setEditor(ButtonPage page) {
        editor = page;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    // ---------------------------------------------------------------- chi si comanda

    /** Vero se ha senso proporlo: mai per telecamere, tracker, router, telefoni. */
    static boolean suits(Verdict.Finding finding) {
        if (finding.tracker || DevicePages.isCamera(finding) || finding.symbol == Symbol.PHONE
                || finding.symbol == Symbol.ROUTER || finding.symbol == Symbol.BABY_MONITOR) {
            return false;
        }
        if (finding.device != null) {
            // Anche se è ancora da guardare: una TV o un altoparlante lo sono per il microfono,
            // finché la persona non li segna. Se sono suoi glielo chiede ask()
            return !finding.device.gateway;
        }
        return finding.source == Verdict.Source.BLUETOOTH && !finding.isActive();
    }

    /** Apre il telecomando; la prima volta chiede se l'apparecchio è suo, e lo segna. */
    void ask(final Verdict.Finding finding) {
        if (finding.trusted) {
            host.openRemote(finding.key);
            return;
        }
        int text = R.string.rem_mine_bluetooth;
        if (finding.device != null) {
            text = R.string.rem_mine_network;
        }
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.rem_mine_title))
            .setMessage(s(text))
            .setPositiveButton(s(R.string.rem_mine_yes), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    if (finding.device != null) {
                        Inspector.setKnown(host, finding.key, finding.name, finding.symbol);
                    } else {
                        Inspector.setTrusted(host, finding.key, true);
                    }
                    host.openRemote(finding.key);
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null)
            .show();
    }

    void setTarget(String newKey) {
        key = newKey;
        serial = false;
        note = "";
        fileNote = "";
        buttons = RemoteStore.buttons(host, key);
    }

    String key() {
        return key;
    }

    boolean isNetwork() {
        return !DevicePages.isSignal(key);
    }

    /** Il collegamento in corso, null se la pagina non è ancora visibile. */
    RemoteLink link() {
        return link;
    }

    List<RemoteButton> buttons() {
        return buttons;
    }

    void saveButtons() {
        RemoteStore.saveButtons(host, key, buttons);
    }

    // ---------------------------------------------------------------- collegamento

    /** Si collega, se non lo è già. Solo mentre la pagina si vede. */
    void startLink() {
        if (link != null) {
            return;
        }
        Verdict.Finding finding = devices.findingFor(key);
        if (finding == null || !finding.trusted || !suits(finding)) {
            return;
        }
        if (finding.device != null) {
            link = new NetLink(host, finding.device, RemoteStore.tokens(host, key), ui.lang,
                watcher);
        } else {
            // Chi non si accoppia si raggiunge lo stesso, ma solo a basso consumo: la porta
            // seriale del Bluetooth classico vuole l'accoppiamento
            boolean bonded = Bonds.get(host, key) != null;
            BluetoothDevice device = Bonds.reach(host, key);
            if (device == null) {
                return;
            }
            if (bonded && (serial || device.getType() == BluetoothDevice.DEVICE_TYPE_CLASSIC)) {
                link = new SerialLink(host, device, ui.lang, watcher);
            } else {
                link = new BleLink(host, device, ui.lang, watcher);
            }
            // La radio è una sola: cercare intanto disturba il collegamento
            host.signals().pause(true);
        }
        Attempts.trying(key, Attempts.Kind.REMOTE);
        link.start();
        if (statusBox != null) {
            draw();
        }
    }

    /**
     * Vero se un pulsante della persona può partire adesso: collegato, o per la rete raggiunto
     * anche se nessuno dei modi che conosco va bene. Mai mentre si aspetta un sì o un codice.
     */
    static boolean canSend(RemoteLink link, boolean network) {
        return link != null && link.open && (link.state == RemoteLink.State.READY
            || network && link.state == RemoteLink.State.CLOSED);
    }

    /** Lo dice agli elenchi: pronto è riuscito, le domande sullo schermo sono in corso. */
    private static void record(String key, RemoteLink.State state) {
        Attempts.Kind remote = Attempts.Kind.REMOTE;
        switch (state) {
            case READY:
                Attempts.done(key, remote);
                break;
            case LOST:
                Attempts.failed(key, remote, Attempts.Why.LOST);
                break;
            case SILENT:
                Attempts.failed(key, remote, Attempts.Why.NO_ANSWER);
                break;
            case REFUSED:
                Attempts.failed(key, remote, Attempts.Why.REFUSED);
                break;
            case CLOSED:
                Attempts.failed(key, remote, Attempts.Why.CLOSED);
                break;
            case UNAVAILABLE:
                Attempts.failed(key, remote, Attempts.Why.RADIO);
                break;
            default:
                Attempts.trying(key, remote);
                break;
        }
    }

    void stopLink() {
        running = null;
        // Una scorciatoia vale per la pagina che ha aperto: tornandoci più tardi non parte
        shot = null;
        later.removeCallbacksAndMessages(null);
        if (link != null) {
            link.leave();
            link = null;
            Attempts.stopped(key, Attempts.Kind.REMOTE);
            if (!isNetwork()) {
                host.signals().pause(false);
            }
        }
    }

    private void retry() {
        note = "";
        stopLink();
        startLink();
        draw();
    }

    // ---------------------------------------------------------------- pagina

    void render() {
        statusBox = null;
        Verdict.Finding finding = devices.findingFor(key);
        if (finding == null) {
            host.root().addView(ui.label(s(R.string.dev_gone), 17, Ui.TEXT, false),
                ui.below(16));
            return;
        }
        buttons = RemoteStore.buttons(host, key);
        statusBox = ui.column();
        statusBox.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.root().addView(statusBox, ui.below(4));
        noteView = ui.label("", 16, Ui.TEXT, true);
        noteView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.root().addView(noteView, ui.below(12));
        keysBox = ui.column();
        host.root().addView(keysBox, ui.below(0));
        ownBox = ui.column();
        host.root().addView(ownBox, ui.below(0));
        keysLook = "";
        draw();
    }

    private RemoteLink.State state() {
        if (link == null) {
            return RemoteLink.State.UNAVAILABLE;
        }
        return link.state;
    }

    /** Lo stato sempre; i tasti solo se sono cambiati, per non toglierli da sotto il dito. */
    private void draw() {
        drawStatus();
        say(note);
        String look = state() + "|" + (link != null && link.open) + "|" + playsHere();
        if (link != null) {
            look = look + link.keys + link.functions.size() + "|" + link.ready.size()
                + "|" + valuesLook();
        }
        if (!look.equals(keysLook)) {
            keysLook = look;
            drawKeys();
            drawOwn();
        }
    }

    /** I valori che cambiano i tasti: lo stato dei pulsanti e «Quando lo lascio lontano». */
    private String valuesLook() {
        StringBuilder out = new StringBuilder();
        for (RemoteButton button : buttons) {
            out.append(hexOf(link.values.get(button.target))).append(',');
        }
        if (link.far != null) {
            out.append(hexOf(link.values.get(link.far.target)));
        }
        return out.toString();
    }

    private static String hexOf(byte[] value) {
        if (value == null) {
            return "";
        }
        return Facts.hex(value, 0, value.length, 60);
    }

    /** Le misure dell'apparecchio, in una riga: "Batteria 87 % · Temperatura 21,5 °C". */
    private String measures() {
        if (link == null || state() != RemoteLink.State.READY) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (BleRules.Function function : link.senses) {
            byte[] value = link.values.get(function.target);
            String text = null;
            if (value != null) {
                text = BleRules.describe(BleRules.senseOf(function), value, ui.lang);
            }
            if (text != null) {
                if (out.length() > 0) {
                    out.append(" · ");
                }
                out.append(text);
            }
        }
        return out.toString();
    }

    private void drawStatus() {
        statusBox.removeAllViews();
        codeField = null;
        RemoteLink.State state = state();
        Verdict.Finding finding = devices.findingFor(key);
        LinearLayout card = ui.card();
        LinearLayout line = ui.line();
        if (state == RemoteLink.State.CONNECTING || state == RemoteLink.State.CONSENT) {
            ProgressBar wheel = new ProgressBar(host);
            wheel.setIndeterminateTintList(ColorStateList.valueOf(Ui.BRAND));
            line.addView(wheel, new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        } else if (finding != null) {
            line.addView(ui.badge(finding, 48));
        }
        LinearLayout texts = ui.column();
        String name = "";
        if (finding != null) {
            name = finding.name;
        }
        texts.addView(ui.lines(ui.label(name, 19, Ui.TEXT, true), 2));
        texts.addView(ui.status(titleOf(state), state == RemoteLink.State.READY, 15),
            ui.below(4));
        line.addView(texts, ui.rest(12));
        card.addView(line);
        String measured = measures();
        if (!measured.isEmpty()) {
            card.addView(ui.label(measured, 16, Ui.BRAND, true), ui.below(10));
        }
        String text = textOf(state);
        if (!text.isEmpty()) {
            card.addView(ui.label(text, 16, Ui.TEXT, false), ui.below(10));
        }
        addSteps(card, state, finding);
        statusBox.addView(card, ui.below(0));
    }

    private String titleOf(RemoteLink.State state) {
        switch (state) {
            case CONNECTING:
                if (isNetwork() && link instanceof NetLink && ((NetLink) link).ways.isEmpty()) {
                    return s(R.string.rem_looking);
                }
                return s(R.string.rem_connecting);
            case CONSENT:
                return s(R.string.rem_consent);
            case CODE:
                return s(R.string.rem_code);
            case READY:
                if (link.title.isEmpty()) {
                    return s(R.string.rem_ready);
                }
                return s(R.string.rem_ready) + " · " + link.title;
            case LOST:
                return s(R.string.rem_lost);
            case SILENT:
                return s(R.string.rem_silent);
            case REFUSED:
                return s(R.string.rem_refused);
            case CLOSED:
                return s(R.string.rem_closed);
            default:
                return s(R.string.rem_unavailable);
        }
    }

    private String textOf(RemoteLink.State state) {
        switch (state) {
            case CONSENT:
                return s(R.string.rem_consent_text);
            case CODE:
                if (!link.words.isEmpty()) {
                    return link.words;
                }
                return s(R.string.rem_code_text);
            case LOST:
                return s(R.string.rem_lost_text);
            case SILENT:
                if (isNetwork()) {
                    return s(R.string.rem_silent_network);
                }
                return s(R.string.rem_silent_bluetooth);
            case REFUSED:
                return s(R.string.rem_refused_text);
            case UNAVAILABLE:
                if (isNetwork()) {
                    return s(R.string.rem_unavailable_network);
                }
                return s(R.string.rem_unavailable_bluetooth);
            default:
                return link.words;
        }
    }

    /** Che cosa può fare la persona adesso, sotto lo stato. */
    private void addSteps(LinearLayout card, RemoteLink.State state, Verdict.Finding finding) {
        if (state == RemoteLink.State.CODE) {
            addCode(card);
        }
        boolean stuck = state == RemoteLink.State.LOST || state == RemoteLink.State.SILENT
            || state == RemoteLink.State.REFUSED || state == RemoteLink.State.UNAVAILABLE
            || state == RemoteLink.State.CLOSED && isNetwork();
        if (stuck || state == RemoteLink.State.CODE && !link.words.isEmpty()) {
            card.addView(ui.secondary(R.drawable.ic_refresh, s(R.string.action_retry),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        retry();
                    }
                }), ui.below(14));
        }
        if (stuck && state != RemoteLink.State.UNAVAILABLE && link instanceof NetLink
                && finding != null && finding.device != null
                && RadioRules.isMac(finding.device.mac)) {
            card.addView(ui.secondary(R.drawable.ic_power, s(R.string.rem_wake),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        ((NetLink) link).wake();
                        say(s(R.string.rem_woken));
                    }
                }), ui.below(10));
        }
        BluetoothDevice device = null;
        if (stuck && link instanceof BleLink) {
            device = Bonds.get(host, key);
        }
        if (device != null && !SerialLink.portsOf(device).isEmpty()) {
            card.addView(ui.secondary(R.drawable.ic_plug, s(R.string.rem_serial),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        serial = true;
                        retry();
                    }
                }), ui.below(10));
        }
        if (link instanceof NetLink && ((NetLink) link).ways.size() > 1) {
            addWays(card, (NetLink) link);
        }
    }

    /** Lo stesso apparecchio a volte si comanda in più modi: il primo è quello con più tasti. */
    private void addWays(LinearLayout card, final NetLink net) {
        card.addView(ui.label(s(R.string.rem_ways), 14, Ui.SOFT, true), ui.below(14));
        for (int index = 0; index < net.ways.size(); index++) {
            if (index == net.way) {
                continue;
            }
            final int number = index;
            LinearLayout chip = ui.chipButton(R.drawable.ic_remote, net.ways.get(index),
                Ui.BRAND_TINT, Ui.BRAND, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        say("");
                        net.choose(number);
                    }
                });
            LinearLayout.LayoutParams params = ui.beside(0);
            params.topMargin = ui.dp(8);
            card.addView(chip, params);
        }
    }

    private void addCode(LinearLayout card) {
        codeField = ui.field(s(R.string.rem_code_hint), "");
        codeField.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        card.addView(codeField, ui.below(10));
        card.addView(ui.primary(R.drawable.ic_check, s(R.string.rem_code_send),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    String code = codeField.getText().toString().trim();
                    if (!code.isEmpty() && link != null) {
                        ui.hideKeyboard(codeField);
                        link.enter(code);
                    }
                }
            }), ui.below(10));
    }

    // ---------------------------------------------------------------- tasti

    /** Vero se la musica del telefono adesso esce da questo apparecchio. */
    private boolean playsHere() {
        return !isNetwork() && Linked.playsAudio(host, key);
    }

    private void drawKeys() {
        keysBox.removeAllViews();
        if (playsHere()) {
            // Non passa dal collegamento: sono i tasti della musica del telefono, che esce da lì
            keysBox.addView(ui.label(s(R.string.rem_music), 16, Ui.SOFT, true), ui.below(4));
            addGroup(MUSIC, true);
        }
        if (link == null || state() != RemoteLink.State.READY) {
            return;
        }
        for (RemoteKey[] group : LAYOUT) {
            if (group == LAYOUT[0]) {
                // Accendi e spegni non hanno un posto loro: si allargano
                addGroup(accepted(group), false);
            } else {
                addGroup(group, false);
            }
        }
        if (!link.ready.isEmpty()) {
            keysBox.addView(ui.label(s(R.string.rem_standard), 16, Ui.SOFT, true), ui.below(22));
            for (final BleRules.Ready command : link.ready) {
                keysBox.addView(ui.secondary(0, command.name, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        byte[] code = command.code;
                        if (code == null) {
                            code = BleRules.clock(Calendar.getInstance());
                        }
                        send(command.function.target, code);
                    }
                }), ui.below(8));
            }
        }
        addFar();
        addRename();
    }

    /**
     * «Quando lo lascio lontano»: lo scrive nell'apparecchio, che poi suona da solo se il
     * collegamento con il telefono cade. Acceso il livello che l'apparecchio dice di avere.
     */
    private void addFar() {
        final BleRules.Function far = link.far;
        if (far == null) {
            return;
        }
        LinearLayout card = ui.card();
        card.addView(ui.label(s(R.string.rem_far), 17, Ui.TEXT, true));
        card.addView(ui.label(s(R.string.rem_far_text), 15, Ui.SOFT, false), ui.below(4));
        String[] names = {s(R.string.rem_far_none), s(R.string.rem_far_mild),
            s(R.string.rem_far_high)};
        int level = BleRules.levelOf(link.values.get(far.target));
        card.addView(ui.segments(null, names, level, false, new Ui.Choice() {
            @Override
            public void onChosen(int index) {
                send(far.target, new byte[] {(byte) index});
            }
        }), ui.below(12));
        keysBox.addView(card, ui.below(16));
    }

    /** «Cambia il nome»: lo scrive nell'apparecchio stesso, se lo accetta. */
    private void addRename() {
        final BleRules.Function rename = link.rename;
        if (rename == null) {
            return;
        }
        keysBox.addView(ui.secondary(R.drawable.ic_edit, s(R.string.rem_rename),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    askName(rename);
                }
            }), ui.below(12));
    }

    private void askName(final BleRules.Function rename) {
        Verdict.Finding finding = devices.findingFor(key);
        String old = "";
        if (finding != null) {
            old = finding.name;
        }
        final EditText field = ui.field(s(R.string.rem_rename_hint), old);
        LinearLayout box = ui.column();
        int pad = ui.dp(20);
        box.setPadding(pad, ui.dp(8), pad, 0);
        box.addView(ui.label(s(R.string.rem_rename_text), 15, Ui.SOFT, false));
        box.addView(field, ui.below(10));
        new AlertDialog.Builder(host)
            .setTitle(s(R.string.rem_rename))
            .setView(box)
            .setPositiveButton(s(R.string.rem_save), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    byte[] code = BleRules.nameCode(field.getText().toString());
                    if (code == null) {
                        say(s(R.string.rem_rename_empty));
                    } else {
                        send(rename.target, code);
                    }
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null)
            .show();
    }

    /**
     * Un gruppo di tasti, tre per riga; le righe senza nessun tasto accettato non ci sono. music:
     * i tasti della musica del telefono, sempre tutti.
     */
    private void addGroup(RemoteKey[] group, boolean music) {
        LinearLayout card = ui.card();
        int rows = 0;
        for (int from = 0; from < group.length; from = from + PER_ROW) {
            LinearLayout line = ui.line();
            boolean any = false;
            for (int index = from; index < Math.min(from + PER_ROW, group.length); index++) {
                // Anche un posto vuoto è alto quanto la riga: con un'altezza sua la riga prende
                // quella, e i tasti accanto spariscono
                View tile = ui.column();
                if (music && group[index] != null) {
                    any = true;
                    tile = tile(group[index], musicListener(group[index]));
                } else if (!music && accepts(group[index])) {
                    any = true;
                    tile = tile(group[index], keyListener(group[index]));
                }
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
                if (index > from) {
                    params.leftMargin = ui.dp(8);
                }
                line.addView(tile, params);
            }
            if (any) {
                int gap = 8;
                if (rows == 0) {
                    gap = 0;
                }
                rows = rows + 1;
                card.addView(line, ui.below(gap));
            }
        }
        if (rows > 0) {
            keysBox.addView(card, ui.below(12));
        }
    }

    private RemoteKey[] accepted(RemoteKey[] group) {
        List<RemoteKey> found = new ArrayList<RemoteKey>();
        for (RemoteKey each : group) {
            if (accepts(each)) {
                found.add(each);
            }
        }
        return found.toArray(new RemoteKey[0]);
    }

    /** Il tasto che fa due cose non serve a chi le ha già separate. */
    private boolean accepts(RemoteKey remoteKey) {
        List<RemoteKey> keys = link.keys;
        if (remoteKey == RemoteKey.POWER && keys.contains(RemoteKey.ON)
                && keys.contains(RemoteKey.OFF)) {
            return false;
        }
        if (remoteKey == RemoteKey.PLAY_PAUSE && keys.contains(RemoteKey.PLAY)
                && keys.contains(RemoteKey.PAUSE)) {
            return false;
        }
        return remoteKey != null && keys.contains(remoteKey);
    }

    private View.OnClickListener keyListener(final RemoteKey remoteKey) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (running != null) {
                    say(s(R.string.rem_seq_wait));
                } else if (link != null) {
                    say("");
                    link.press(remoteKey);
                }
            }
        };
    }

    private View.OnClickListener musicListener(final RemoteKey remoteKey) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                music(host, remoteKey);
            }
        };
    }

    /**
     * Un tasto della musica del telefono: brani al lettore in corso, volume a quello della
     * musica, con la barra di Android a mostrarlo. Nessun permesso.
     */
    static void music(Context context, RemoteKey remoteKey) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) {
            return;
        }
        if (remoteKey == RemoteKey.VOLUME_UP || remoteKey == RemoteKey.VOLUME_DOWN) {
            int way = AudioManager.ADJUST_LOWER;
            if (remoteKey == RemoteKey.VOLUME_UP) {
                way = AudioManager.ADJUST_RAISE;
            }
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, AudioManager.FLAG_SHOW_UI);
            return;
        }
        int code = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        if (remoteKey == RemoteKey.NEXT) {
            code = KeyEvent.KEYCODE_MEDIA_NEXT;
        } else if (remoteKey == RemoteKey.PREVIOUS) {
            code = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
        }
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private View tile(final RemoteKey remoteKey, View.OnClickListener listener) {
        LinearLayout tile = ui.column();
        tile.setGravity(Gravity.CENTER);
        tile.setMinimumHeight(ui.dp(60));
        tile.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(8));
        int ink = Ui.BRAND;
        int back = Ui.BRAND_TINT;
        if (remoteKey == RemoteKey.OK) {
            ink = Ui.WHITE;
            back = Ui.BRAND;
        } else if (remoteKey == RemoteKey.OFF) {
            ink = Ui.NEUTRAL;
            back = Ui.NEUTRAL_TINT;
        }
        tile.setBackground(ui.pressable(ui.rounded(back, 16)));
        int drawable = drawableOf(remoteKey);
        if (drawable != 0) {
            View icon = ui.icon(drawable, ink, 28);
            icon.setRotation(rotationOf(remoteKey));
            tile.addView(icon);
        }
        boolean digit = remoteKey.group == RemoteKey.Group.DIGITS;
        // Frecce e simboli del lettore si capiscono da soli, gli altri no
        if (drawable == 0 || remoteKey.group == RemoteKey.Group.POWER
                || remoteKey == RemoteKey.MUTE) {
            int size = 14;
            if (digit || remoteKey == RemoteKey.OK || remoteKey == RemoteKey.WARMER
                    || remoteKey == RemoteKey.COOLER) {
                size = 22;
            }
            TextView face = ui.lines(ui.label(remoteKey.face(ui.lang), size, ink, true), 2);
            face.setGravity(Gravity.CENTER);
            tile.addView(face);
        }
        ui.makeButton(tile, remoteKey.label(ui.lang), listener);
        return tile;
    }

    private static int drawableOf(RemoteKey remoteKey) {
        switch (remoteKey) {
            case POWER:
            case ON:
            case OFF:
                return R.drawable.ic_power;
            case UP:
            case DOWN:
            case LEFT:
            case RIGHT:
                return R.drawable.ic_chevron;
            case BACK:
                return R.drawable.ic_back;
            case HOME:
                return R.drawable.ic_home;
            case MENU:
                return R.drawable.ic_menu;
            case MUTE:
                return R.drawable.ic_volume_off;
            case PLAY:
            case PLAY_PAUSE:
                return R.drawable.ic_play;
            case PAUSE:
                return R.drawable.ic_pause;
            case STOP:
                return R.drawable.ic_stop;
            case PREVIOUS:
            case NEXT:
                return R.drawable.ic_skip;
            case REWIND:
            case FORWARD:
                return R.drawable.ic_fast;
            default:
                return 0;
        }
    }

    /** Gli stessi disegni, girati: quelli di partenza guardano a destra. */
    private static float rotationOf(RemoteKey remoteKey) {
        switch (remoteKey) {
            case UP:
                return 270f;
            case DOWN:
                return 90f;
            case LEFT:
            case PREVIOUS:
            case REWIND:
                return 180f;
            default:
                return 0f;
        }
    }

    // ---------------------------------------------------------------- pulsanti della persona

    private void drawOwn() {
        ownBox.removeAllViews();
        boolean possible = link != null && link.open;
        if (possible || !buttons.isEmpty()) {
            drawButtons(possible);
        }
        addMore();
    }

    private void drawButtons(boolean possible) {
        ownBox.addView(ui.label(s(R.string.rem_own), 16, Ui.SOFT, true), ui.below(22));
        if (buttons.isEmpty()) {
            ownBox.addView(ui.label(s(R.string.rem_own_none), 15, Ui.TEXT, false), ui.below(6));
        }
        for (int index = 0; index < buttons.size(); index++) {
            ownBox.addView(ownRow(index, possible), ui.below(8));
        }
        if (possible) {
            ownBox.addView(ui.secondary(R.drawable.ic_add, s(R.string.rem_new),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        edit(-1);
                    }
                }), ui.below(12));
        }
        if (possible && plainCount() >= 2) {
            ownBox.addView(ui.secondary(R.drawable.ic_play, s(R.string.rem_seq_new),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        editSequence(-1);
                    }
                }), ui.below(10));
        }
    }

    /** Quanti pulsanti non sono sequenze: solo quelli possono entrare in una. */
    private int plainCount() {
        int count = 0;
        for (RemoteButton button : buttons) {
            if (!button.isSequence()) {
                count = count + 1;
            }
        }
        return count;
    }

    private View ownRow(final int index, boolean possible) {
        final RemoteButton button = buttons.get(index);
        LinearLayout line = ui.line();
        int icon = 0;
        if (button.isSequence()) {
            icon = R.drawable.ic_play;
        }
        LinearLayout press = ui.primary(icon, button.name, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (button.isSequence()) {
                    play(button);
                } else {
                    send(button.target, button.code);
                }
            }
        });
        if (!possible) {
            press = ui.button(0, button.name, Ui.NEUTRAL_TINT, Ui.NEUTRAL, null);
            press.setEnabled(false);
        }
        line.addView(press, ui.rest(0));
        line.addView(ui.iconButton(R.drawable.ic_edit, s(R.string.rem_edit_named, button.name),
            Ui.SOFT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (button.isSequence()) {
                        editSequence(index);
                    } else {
                        edit(index);
                    }
                }
            }));
        LinearLayout row = ui.column();
        row.addView(line);
        byte[] now = null;
        if (link != null && !button.isSequence()) {
            now = link.values.get(button.target);
        }
        if (button.isSequence()) {
            row.addView(ui.label(joined(button.steps), 14, Ui.SOFT, false), ui.below(4));
        } else if (now != null && Arrays.equals(now, button.code)) {
            // Lo stato letto dall'apparecchio: se è il codice di questo pulsante, è già così
            row.addView(ui.status(s(R.string.rem_state_same), true, 14), ui.below(4));
        } else if (now != null) {
            row.addView(ui.status(s(R.string.rem_state_now, textOf(now)), false, 14),
                ui.below(4));
        }
        String timed = timesOf(button);
        if (!timed.isEmpty()) {
            LinearLayout when = ui.line();
            when.addView(ui.icon(R.drawable.ic_clock, Ui.BRAND, 16));
            when.addView(ui.label(timed, 14, Ui.BRAND, true), ui.rest(6));
            row.addView(when, ui.below(4));
        }
        return row;
    }

    /** Gli orari di un pulsante in una riga: "ogni giorno alle 7:30 · una volta, alle 22:00". */
    private String timesOf(RemoteButton button) {
        StringBuilder out = new StringBuilder();
        for (Schedule timer : Timers.of(host, key, button.name)) {
            if (out.length() > 0) {
                out.append(" · ");
            }
            out.append(timer.describe(ui.lang));
        }
        return out.toString();
    }

    private void edit(int index) {
        note = "";
        editor.setButton(index);
        host.open(MainActivity.PAGE_BUTTON);
    }

    private static String joined(List<String> steps) {
        StringBuilder out = new StringBuilder();
        for (String step : steps) {
            if (out.length() > 0) {
                out.append(" → ");
            }
            out.append(step);
        }
        return out.toString();
    }

    // ---------------------------------------------------------------- sequenze

    /**
     * Fa o cambia una sequenza: si toccano i pulsanti nell'ordine in cui devono partire. Solo
     * pulsanti, mai altre sequenze.
     */
    private void editSequence(final int index) {
        final List<String> chosen = new ArrayList<String>();
        String name = "";
        if (index >= 0) {
            chosen.addAll(buttons.get(index).steps);
            name = buttons.get(index).name;
        }
        final EditText field = ui.field(s(R.string.rem_seq_name_hint), name);
        LinearLayout box = ui.column();
        int pad = ui.dp(20);
        box.setPadding(pad, ui.dp(8), pad, ui.dp(8));
        box.addView(ui.label(s(R.string.rem_seq_text), 15, Ui.SOFT, false));
        box.addView(field, ui.below(10));
        LinearLayout list = ui.column();
        box.addView(list, ui.below(4));
        drawChoices(list, chosen);
        if (index >= 0) {
            addLater(box, buttons.get(index));
        }
        ScrollView scroll = new ScrollView(host);
        scroll.addView(box);
        AlertDialog.Builder builder = new AlertDialog.Builder(host)
            .setTitle(s(R.string.rem_seq_title))
            .setView(scroll)
            .setPositiveButton(s(R.string.rem_save), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    saveSequence(index, field.getText().toString(), chosen);
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null);
        if (index >= 0) {
            builder.setNeutralButton(s(R.string.rem_delete), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    Timers.forget(host, key, buttons.get(index).name);
                    buttons.remove(index);
                    changed();
                }
            });
        }
        builder.show();
    }

    /** Ciò che si fa con una sequenza già salvata, fuori da questa pagina. */
    private void addLater(LinearLayout box, final RemoteButton saved) {
        box.addView(ui.secondary(R.drawable.ic_home, s(R.string.rem_home_action),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    pinHome(saved);
                }
            }), ui.below(16));
        box.addView(ui.secondary(R.drawable.ic_clock, s(R.string.rem_timer_action),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    askTimer(saved);
                }
            }), ui.below(8));
    }

    private void drawChoices(final LinearLayout list, final List<String> chosen) {
        list.removeAllViews();
        for (final RemoteButton button : buttons) {
            if (button.isSequence()) {
                continue;
            }
            int at = chosen.indexOf(button.name);
            View.OnClickListener toggle = new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (chosen.contains(button.name)) {
                        chosen.remove(button.name);
                    } else if (chosen.size() < RemoteButton.MAX_STEPS) {
                        chosen.add(button.name);
                    }
                    drawChoices(list, chosen);
                }
            };
            LinearLayout row = ui.secondary(0, button.name, toggle);
            if (at >= 0) {
                row = ui.primary(0, (at + 1) + ". " + button.name, toggle);
            }
            list.addView(row, ui.below(8));
        }
    }

    private void saveSequence(int index, String name, List<String> chosen) {
        RemoteButton sequence = RemoteButton.sequence(name, chosen);
        if (sequence == null) {
            say(s(R.string.rem_seq_need));
            return;
        }
        if (index >= 0) {
            Timers.rename(host, key, buttons.get(index).name, key, sequence.name);
            buttons.set(index, sequence);
        } else if (buttons.size() >= RemoteButton.MAX_BUTTONS) {
            say(s(R.string.rem_full, RemoteButton.MAX_BUTTONS));
            return;
        } else {
            buttons.add(sequence);
        }
        changed();
    }

    /** I pulsanti sono cambiati qui: si salvano e si ridisegnano. */
    private void changed() {
        saveButtons();
        keysLook = "";
        draw();
    }

    /** Fa partire una sequenza: un passo, la sua risposta, una pausa, il passo dopo. */
    private void play(RemoteButton sequence) {
        if (running != null) {
            say(s(R.string.rem_seq_wait));
            return;
        }
        List<RemoteButton> steps = RemoteButton.stepsOf(sequence, buttons);
        if (steps.isEmpty() || link == null || !link.open) {
            say(s(R.string.rem_failed));
            return;
        }
        running = steps;
        runAt = 0;
        runName = sequence.name;
        nextStep.run();
    }

    private final Runnable nextStep = new Runnable() {
        @Override
        public void run() {
            if (running == null) {
                return;
            }
            if (link == null || !link.open) {
                running = null;
                say(s(R.string.rem_failed));
                return;
            }
            RemoteButton step = running.get(runAt);
            runAt = runAt + 1;
            say(s(R.string.rem_seq_step, runAt, running.size(), step.name));
            link.send(step.target, step.code);
        }
    };

    /**
     * Com'è andato un passo. Se non è arrivato, o non si sa, la sequenza si ferma: ciò che
     * viene dopo potrebbe avere senso solo dopo di lui.
     */
    private void stepDone(RemoteLink.Result result, String words) {
        boolean good = result == RemoteLink.Result.DONE || result == RemoteLink.Result.SENT;
        if (good && runAt < running.size()) {
            later.postDelayed(nextStep, STEP_GAP_MS);
        } else if (good) {
            running = null;
            say(s(R.string.rem_seq_done, runName));
        } else {
            String failed = running.get(runAt - 1).name;
            running = null;
            say(s(R.string.rem_seq_stopped, failed, wordsOf(result, words)));
        }
    }

    /** Un tocco, un comando. */
    void send(String target, byte[] code) {
        if (running != null) {
            say(s(R.string.rem_seq_wait));
            return;
        }
        if (link != null && link.open) {
            say("");
            link.send(target, code);
        } else {
            say(s(R.string.rem_failed));
        }
    }

    // ---------------------------------------------------------------- schermata Home

    /**
     * Mette un pulsante o una sequenza sulla schermata Home, se il launcher lo sa fare: lo chiede
     * lui alla persona. Nessun permesso: requestPinShortcut c'è dall'API 26, il minSdk.
     */
    void pinHome(RemoteButton button) {
        ShortcutManager manager = (ShortcutManager) host.getSystemService(
            Context.SHORTCUT_SERVICE);
        if (manager == null || !manager.isRequestPinShortcutSupported()) {
            say(s(R.string.rem_home_unsupported));
            return;
        }
        Intent intent = new Intent(host, MainActivity.class);
        intent.setAction(ACTION_SHORTCUT);
        intent.putExtra(EXTRA_KEY, key);
        intent.putExtra(EXTRA_BUTTON, button.name);
        intent.putExtra(EXTRA_SECRET, secret(host));
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        String device = nameOf(key);
        String longName = button.name;
        if (!device.isEmpty()) {
            longName = button.name + " · " + device;
        }
        try {
            ShortcutInfo info = new ShortcutInfo.Builder(host, "remote:" + key + "/" + button.name)
                .setShortLabel(button.name)
                .setLongLabel(longName)
                .setIcon(Icon.createWithResource(host, R.mipmap.ic_launcher))
                .setIntent(intent)
                .build();
            if (manager.requestPinShortcut(info, null)) {
                say(s(R.string.rem_home_asked));
            } else {
                say(s(R.string.rem_home_unsupported));
            }
        } catch (RuntimeException refused) {
            // Telefono bloccato, o una scorciatoia con lo stesso nome spenta: non si mette
            say(s(R.string.rem_home_unsupported));
        }
    }

    /**
     * Il segreto di questa installazione, che sta in ogni scorciatoia: MainActivity si apre da
     * qualunque app, e senza di lui un intent non fa partire nulla. 128 bit casuali, nelle
     * preferenze private, escluse dal backup.
     */
    static String secret(Context context) {
        SharedPreferences preferences = Inspector.preferences(context);
        String saved = preferences.getString(KEY_SECRET, "");
        if (saved.length() == 32) {
            return saved;
        }
        byte[] raw = new byte[16];
        new SecureRandom().nextBytes(raw);
        StringBuilder made = new StringBuilder();
        for (byte one : raw) {
            made.append(String.format(Locale.ROOT, "%02x", one & 0xFF));
        }
        preferences.edit().putString(KEY_SECRET, made.toString()).apply();
        return made.toString();
    }

    /** Confronto a tempo costante: il tempo della risposta non deve dire quante cifre vanno. */
    static boolean isSecret(Context context, String given) {
        String saved = Inspector.preferences(context).getString(KEY_SECRET, "");
        if (given == null || saved.length() != 32) {
            return false;
        }
        return MessageDigest.isEqual(saved.getBytes(StandardCharsets.UTF_8),
            given.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Una scorciatoia toccata: vero se va aperto il telecomando. Il pulsante parte una volta, e
     * solo con il segreto giusto e da un tocco vero, non da una schermata ripresa dai recenti.
     */
    boolean fromShortcut(Intent intent) {
        String chosen = intent.getStringExtra(EXTRA_KEY);
        if (!ACTION_SHORTCUT.equals(intent.getAction()) || chosen == null || chosen.isEmpty()
                || chosen.length() > 200) {
            return false;
        }
        // Un collegamento ancora aperto è di un'altra pagina, forse di un altro apparecchio
        stopLink();
        setTarget(chosen);
        String name = intent.getStringExtra(EXTRA_BUTTON);
        boolean tapped = (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
        if (tapped && name != null && isSecret(host, intent.getStringExtra(EXTRA_SECRET))) {
            shot = name;
            shotAt = SystemClock.elapsedRealtime();
            later.postDelayed(giveUp, SHOT_MS);
        }
        return true;
    }

    /** Appena l'apparecchio è pronto parte il pulsante della scorciatoia, una volta. */
    private void fireShot() {
        if (shot == null || !canSend(link, isNetwork())) {
            return;
        }
        String name = shot;
        shot = null;
        later.removeCallbacks(giveUp);
        if (SystemClock.elapsedRealtime() - shotAt > SHOT_MS) {
            say(s(R.string.rem_home_late, name));
            return;
        }
        for (RemoteButton button : buttons) {
            if (button.name.equals(name) && button.isSequence()) {
                play(button);
                return;
            } else if (button.name.equals(name)) {
                send(button.target, button.code);
                return;
            }
        }
        say(s(R.string.rem_home_gone, name));
    }

    private final Runnable giveUp = new Runnable() {
        @Override
        public void run() {
            if (shot != null) {
                String name = shot;
                shot = null;
                say(s(R.string.rem_home_late, name));
            }
        }
    };

    // ---------------------------------------------------------------- a orario

    /**
     * «A orario»: gli orari già messi, con la croce per toglierli, e uno nuovo, nei giorni scelti
     * o una volta sola. L'ora la sceglie la persona dopo, con l'orologio di Android.
     */
    void askTimer(final RemoteButton saved) {
        final LinearLayout box = ui.column();
        int pad = ui.dp(20);
        box.setPadding(pad, ui.dp(8), pad, ui.dp(8));
        final AlertDialog[] shown = new AlertDialog[1];
        for (final Schedule timer : Timers.of(host, key, saved.name)) {
            LinearLayout line = ui.line();
            line.addView(ui.label(timer.describe(ui.lang), 16, Ui.TEXT, true), ui.rest(0));
            line.addView(ui.iconButton(R.drawable.ic_close, s(R.string.rem_timer_remove,
                timer.describe(ui.lang)), Ui.SOFT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Timers.remove(host, timer.id);
                        shown[0].dismiss();
                        say(s(R.string.rem_timer_removed));
                        changed();
                    }
                }));
            box.addView(line, ui.below(4));
        }
        box.addView(ui.label(s(R.string.rem_timer_text, Schedule.MAX), 15, Ui.SOFT, false),
            ui.below(8));
        final int[] days = {Schedule.EVERY_DAY};
        final boolean[] once = {false};
        final LinearLayout dayBox = ui.line();
        box.addView(ui.segments(null, new String[] {s(R.string.rem_timer_weekly),
            s(R.string.rem_timer_once)}, 0, false, new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    once[0] = index == 1;
                    dayBox.setVisibility(BluetoothPages.visible(!once[0]));
                }
            }), ui.below(12));
        drawDays(dayBox, days);
        box.addView(dayBox, ui.below(12));
        ScrollView scroll = new ScrollView(host);
        scroll.addView(box);
        shown[0] = new AlertDialog.Builder(host)
            .setTitle(s(R.string.rem_timer_title, saved.name))
            .setView(scroll)
            .setPositiveButton(s(R.string.rem_timer_pick), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    pickTime(saved.name, days[0], once[0]);
                }
            })
            .setNegativeButton(s(R.string.action_not_now), null)
            .show();
    }

    /** I sette giorni, ognuno acceso o spento con un tocco. */
    private void drawDays(final LinearLayout dayBox, final int[] days) {
        dayBox.removeAllViews();
        String[] names = s(R.string.rem_timer_days).split(",");
        for (int day = 0; day < 7 && day < names.length; day++) {
            final int bit = 1 << day;
            boolean on = (days[0] & bit) != 0;
            int ink = Ui.NEUTRAL;
            int back = Ui.NEUTRAL_TINT;
            if (on) {
                ink = Ui.WHITE;
                back = Ui.BRAND;
            }
            TextView tile = ui.label(names[day].trim(), 15, ink, true);
            tile.setGravity(Gravity.CENTER);
            tile.setMinHeight(ui.dp(48));
            tile.setBackground(ui.pressable(ui.rounded(back, 12)));
            tile.setSelected(on);
            ui.makeButton(tile, names[day].trim(), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    days[0] = days[0] ^ bit;
                    drawDays(dayBox, days);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            if (day > 0) {
                params.leftMargin = ui.dp(4);
            }
            dayBox.addView(tile, params);
        }
    }

    private void pickTime(final String name, final int days, final boolean once) {
        if (!once && days == 0) {
            say(s(R.string.rem_timer_no_days));
            return;
        }
        new TimePickerDialog(host, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int hour, int minute) {
                addTimer(name, days, once, hour, minute);
            }
        }, 7, 30, DateFormat.is24HourFormat(host)).show();
    }

    /** Mette l'orario e arma la sveglia; al più Schedule.MAX in tutto. */
    void addTimer(String name, int days, boolean once, int hour, int minute) {
        Schedule timer = Schedule.weekly(key, name, hour, minute, days);
        if (once) {
            timer = Schedule.once(key, name, hour, minute, System.currentTimeMillis(),
                TimeZone.getDefault());
        }
        if (timer == null) {
            say(s(R.string.rem_failed));
        } else if (!Timers.add(host, timer)) {
            say(s(R.string.rem_timer_full, Schedule.MAX));
        } else {
            say(s(R.string.rem_timer_set, name, timer.describe(ui.lang)));
            changed();
        }
    }

    // ---------------------------------------------------------------- file

    /** «Altro»: i pulsanti in un file, per tenerli da parte o passarli a un altro telefono. */
    private void addMore() {
        LinearLayout card = ui.card();
        card.addView(ui.label(s(R.string.rem_export_card), 17, Ui.TEXT, true));
        card.addView(ui.label(s(R.string.rem_export_text), 15, Ui.SOFT, false), ui.below(4));
        if (!buttons.isEmpty()) {
            card.addView(ui.secondary(R.drawable.ic_save, s(R.string.rem_export_action),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        chooseFile(true);
                    }
                }), ui.below(12));
        }
        card.addView(ui.secondary(R.drawable.ic_storage, s(R.string.rem_export_import),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    chooseFile(false);
                }
            }), ui.below(10));
        if (!fileNote.isEmpty()) {
            TextView told = ui.label(fileNote, 15, Ui.TEXT, true);
            told.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            card.addView(told, ui.below(12));
        }
        ownBox.addView(card, ui.below(22));
    }

    /** Dove scrivere o da dove leggere lo sceglie la persona, nei documenti di Android. */
    private void chooseFile(boolean export) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        int request = REQUEST_IMPORT;
        // Un file arrivato per posta può non dire di essere JSON: si legge con i suoi limiti
        String type = "*/*";
        if (export) {
            intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            request = REQUEST_EXPORT;
            type = "application/json";
            intent.putExtra(Intent.EXTRA_TITLE, s(R.string.rem_export_file, nameOf(key)));
        }
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(type);
        Inspector.preferences(host).edit().putString(KEY_FILE, key).apply();
        try {
            host.startActivityForResult(intent, request);
        } catch (RuntimeException error) {
            showFile(s(R.string.room_no_app));
        }
    }

    private String nameOf(String chosen) {
        Verdict.Finding finding = devices.findingFor(chosen);
        if (finding == null) {
            return "";
        }
        return finding.name;
    }

    /** La risposta dei documenti di Android; falso se non era per i pulsanti. */
    boolean onResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_EXPORT && requestCode != REQUEST_IMPORT) {
            return false;
        }
        final String chosen = Inspector.preferences(host).getString(KEY_FILE, "");
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null
                || chosen.isEmpty()) {
            return true;
        }
        if (!chosen.equals(key) || !MainActivity.PAGE_REMOTE.equals(host.currentPage())) {
            setTarget(chosen);
            host.open(MainActivity.PAGE_REMOTE);
        }
        final Uri uri = data.getData();
        if (requestCode == REQUEST_EXPORT) {
            final byte[] text = RemoteButton.exported(nameOf(chosen),
                RemoteStore.buttons(host, chosen)).getBytes(StandardCharsets.UTF_8);
            new Thread("sentinella-export") {
                @Override
                public void run() {
                    told(chosen, write(uri, text));
                }
            }.start();
        } else {
            new Thread("sentinella-import") {
                @Override
                public void run() {
                    final String text = read(uri);
                    files.post(new Runnable() {
                        @Override
                        public void run() {
                            imported(chosen, text);
                        }
                    });
                }
            }.start();
        }
        return true;
    }

    private String write(Uri uri, byte[] text) {
        try (OutputStream out = host.getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) {
                return s(R.string.rem_export_failed);
            }
            out.write(text);
            return s(R.string.rem_export_done);
        } catch (IOException error) {
            return s(R.string.rem_export_failed);
        } catch (RuntimeException error) {
            // Un'app dei documenti che sparisce o nega il permesso proprio adesso
            return s(R.string.rem_export_failed);
        }
    }

    /**
     * Il file scelto, al più MAX_FILE byte: arriva da fuori, e può essere qualunque cosa. Null se
     * non si legge, un testo vuoto se è troppo grande.
     */
    private String read(Uri uri) {
        byte[] buffer = new byte[MAX_FILE + 1];
        int count = 0;
        try (InputStream in = host.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return null;
            }
            int got = 0;
            while (got >= 0 && count < buffer.length) {
                got = in.read(buffer, count, buffer.length - count);
                if (got > 0) {
                    count = count + got;
                }
            }
        } catch (IOException error) {
            return null;
        } catch (RuntimeException error) {
            return null;
        }
        if (count > MAX_FILE) {
            return "";
        }
        return new String(buffer, 0, count, StandardCharsets.UTF_8);
    }

    /** Aggiunge in fondo i pulsanti del file, senza cancellare quelli che ci sono. */
    private void imported(String chosen, String text) {
        if (text == null) {
            told(chosen, s(R.string.rem_export_unread));
            return;
        }
        if (text.isEmpty()) {
            told(chosen, s(R.string.rem_export_big, MAX_FILE / 1024));
            return;
        }
        List<RemoteButton> found = RemoteButton.load(text);
        int total = Math.max(RemoteButton.countIn(text), found.size());
        if (found.isEmpty()) {
            told(chosen, s(R.string.rem_export_empty));
            return;
        }
        List<RemoteButton> all = RemoteStore.buttons(host, chosen);
        int added = RemoteButton.merge(all, found);
        RemoteStore.saveButtons(host, chosen, all);
        if (chosen.equals(key)) {
            buttons = all;
        }
        told(chosen, s(R.string.rem_export_added, added, total - added));
    }

    /** Dal thread dei file o da quello grafico: lo scrive nella scheda, se è ancora lì. */
    private void told(final String chosen, final String text) {
        files.post(new Runnable() {
            @Override
            public void run() {
                if (chosen.equals(key)) {
                    showFile(text);
                }
            }
        });
    }

    private void showFile(String text) {
        fileNote = text;
        if (statusBox != null && MainActivity.PAGE_REMOTE.equals(host.currentPage())) {
            keysLook = "";
            draw();
        }
    }

    // ---------------------------------------------------------------- esiti

    /** Scrive com'è andata, nella pagina che si sta guardando. */
    void say(String text) {
        note = text;
        TextView view = noteView;
        if (editor != null && MainActivity.PAGE_BUTTON.equals(host.currentPage())) {
            view = editor.noteView();
        }
        if (view == null) {
            return;
        }
        if (text.isEmpty() && view == noteView && state() == RemoteLink.State.READY) {
            // Il suo posto resta: se no a ogni tocco i tasti scappano da sotto il dito
            view.setVisibility(View.INVISIBLE);
            return;
        }
        view.setText(text);
        view.setVisibility(BluetoothPages.visible(!text.isEmpty()));
    }

    private String wordsOf(RemoteLink.Result result, String words) {
        switch (result) {
            case DONE:
                return s(R.string.rem_done);
            case SENT:
                return s(R.string.rem_sent);
            case REFUSED:
                return s(R.string.rem_no, words);
            case UNKNOWN:
                return s(R.string.rem_unknown);
            default:
                if (words.isEmpty()) {
                    return s(R.string.rem_failed);
                }
                return s(R.string.rem_failed) + " " + words;
        }
    }

    /** Ciò che l'apparecchio dice: testo se si legge, altrimenti cifre. Mai troppo lungo. */
    static String textOf(byte[] value) {
        if (RemoteButton.isReadable(value)) {
            return "«" + Facts.text(value, 0, value.length, 200) + "»";
        }
        return Facts.hex(value, 0, value.length, 60);
    }
}
