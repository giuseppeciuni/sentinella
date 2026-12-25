package com.ciunix.sentinella;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * La pagina dove la persona fa un pulsante del telecomando, o lo cambia: come si chiama, a quale
 * funzione parla, che codice manda. Il codice lo scrive lei: qui non se ne propone nessuno, perché
 * uno sbagliato può bloccare l'apparecchio. Lo si può provare prima di salvarlo.
 */
class ButtonPage {

    private static final NetCommand.Way[] WAYS = NetCommand.Way.values();
    private static final String[] METHODS = {"GET", "POST", "PUT"};

    private final MainActivity host;
    private final Ui ui;
    private final RemotePages remote;
    /** Posto nell'elenco, -1 se è nuovo. */
    private int index = -1;
    private RemoteButton draft = new RemoteButton();
    // Per un apparecchio di rete, il bersaglio a pezzi
    private int way = 0;
    private int method = 0;
    private String port = "80";
    private String path = "/";

    private EditText nameField = null;
    private EditText codeField = null;
    private EditText portField = null;
    private EditText pathField = null;
    private LinearLayout whereBox = null;
    private LinearLayout valueBox = null;
    private TextView noteView = null;
    private String typed = "";
    private String whereLook = "";

    ButtonPage(MainActivity host, Ui ui, RemotePages remote) {
        this.host = host;
        this.ui = ui;
        this.remote = remote;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    void setButton(int newIndex) {
        index = newIndex;
        draft = new RemoteButton();
        way = 0;
        method = 0;
        port = "80";
        path = "/";
        if (index >= 0) {
            RemoteButton saved = remote.buttons().get(index);
            draft.name = saved.name;
            draft.target = saved.target;
            draft.code = saved.code;
            draft.text = saved.text;
            NetCommand command = NetCommand.of(saved.target);
            if (command != null) {
                way = command.way.ordinal();
                port = String.valueOf(command.port);
                path = command.path;
                for (int each = 0; each < METHODS.length; each++) {
                    if (METHODS[each].equals(command.method)) {
                        method = each;
                    }
                }
            }
        } else {
            // Su una pagina web si scrive testo; a una funzione Bluetooth quasi sempre cifre
            draft.text = remote.isNetwork();
        }
        typed = RemoteButton.write(draft.code, draft.text);
        nameField = null;
    }

    String title() {
        if (index >= 0) {
            return s(R.string.rem_edit);
        }
        return s(R.string.rem_new);
    }

    TextView noteView() {
        return noteView;
    }

    // ---------------------------------------------------------------- disegno

    void render() {
        keep();
        LinearLayout box = ui.card();
        nameField = ui.field(s(R.string.rem_name_hint), draft.name);
        nameField.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        addField(box, s(R.string.rem_name), nameField, 0);
        host.root().addView(box, ui.below(4));
        whereBox = ui.card();
        whereLook = "";
        host.root().addView(whereBox, ui.below(12));
        drawWhere();
        LinearLayout codeBox = ui.card();
        codeBox.addView(ui.segments(null, new String[] {s(R.string.rem_hex),
            s(R.string.rem_text)}, formOf(draft.text), false, new Ui.Choice() {
                @Override
                public void onChosen(int chosen) {
                    changeForm(chosen == 1);
                }
            }));
        codeField = ui.field("", typed);
        codeField.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        codeField.setSingleLine(false);
        addField(codeBox, s(R.string.rem_code_title), codeField, 14);
        showHint();
        codeBox.addView(ui.label(s(R.string.rem_code_where), 14, Ui.SOFT, false), ui.below(6));
        valueBox = ui.column();
        valueBox.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        codeBox.addView(valueBox, ui.below(0));
        drawRead(null);
        host.root().addView(codeBox, ui.below(12));
        addCare();
        noteView = ui.label("", 16, Ui.TEXT, true);
        noteView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        noteView.setVisibility(View.GONE);
        host.root().addView(noteView, ui.below(12));
        addButtons();
    }

    private static int formOf(boolean text) {
        if (text) {
            return 1;
        }
        return 0;
    }

    private void addField(LinearLayout box, String name, EditText field, int topDp) {
        TextView label = ui.label(name, 16, Ui.TEXT, true);
        label.setLabelFor(field.getId());
        box.addView(label, ui.below(topDp));
        box.addView(field, ui.below(2));
    }

    /** Su che cosa va guardato mentre si prova: è una riga che resta anche a chi ha fretta. */
    private void addCare() {
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.setBackground(ui.rounded(Ui.WARN_TINT, 18));
        line.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        line.addView(ui.icon(R.drawable.ic_alert, Ui.WARN, 24));
        line.addView(ui.label(s(R.string.rem_careful), 15, Ui.TEXT, false), ui.rest(12));
        host.root().addView(line, ui.below(12));
    }

    private void addButtons() {
        host.root().addView(ui.secondary(R.drawable.ic_play, s(R.string.rem_try),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (check(false)) {
                        remote.send(draft.target, draft.code);
                    }
                }
            }), ui.below(12));
        host.root().addView(ui.primary(R.drawable.ic_check, s(R.string.rem_save),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (check(true)) {
                        save();
                    }
                }
            }), ui.below(10));
        if (index >= 0) {
            // Per ciò che è già salvato: la scorciatoia porta il pulsante com'è adesso
            final RemoteButton saved = remote.buttons().get(index);
            host.root().addView(ui.secondary(R.drawable.ic_home, s(R.string.rem_home_action),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        remote.pinHome(saved);
                    }
                }), ui.below(10));
            host.root().addView(ui.secondary(R.drawable.ic_clock, s(R.string.rem_timer_action),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        remote.askTimer(saved);
                    }
                }), ui.below(10));
            host.root().addView(ui.button(R.drawable.ic_trash, s(R.string.rem_delete),
                Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        Timers.forget(host, remote.key(), remote.buttons().get(index).name);
                        remote.buttons().remove(index);
                        close();
                    }
                }), ui.below(10));
        }
    }

    // ---------------------------------------------------------------- dove va

    private void drawWhere() {
        if (remote.isNetwork()) {
            drawNetwork();
        } else {
            drawFunctions();
        }
    }

    private List<BleRules.Function> functions() {
        if (remote.link() == null) {
            return new ArrayList<BleRules.Function>();
        }
        return remote.link().functions;
    }

    /** Le funzioni che accettano comandi, una sola scelta; quella scelta resta segnata. */
    private void drawFunctions() {
        String look = draft.target + functions().size();
        if (look.equals(whereLook)) {
            return;
        }
        whereLook = look;
        whereBox.removeAllViews();
        whereBox.addView(ui.label(s(R.string.rem_where), 16, Ui.TEXT, true));
        if (functions().isEmpty()) {
            whereBox.addView(ui.label(s(R.string.rem_connecting), 15, Ui.SOFT, false),
                ui.below(6));
            return;
        }
        whereBox.addView(ui.label(s(R.string.rem_where_text), 14, Ui.SOFT, false), ui.below(4));
        if (functions().size() == 1 && draft.target.isEmpty()) {
            draft.target = functions().get(0).target;
        }
        for (final BleRules.Function function : functions()) {
            boolean chosen = function.target.equals(draft.target);
            int ink = Ui.TEXT;
            int soft = Ui.SOFT;
            int back = Ui.PAGE;
            if (chosen) {
                ink = Ui.WHITE;
                soft = Ui.BRAND_TINT;
                back = Ui.BRAND;
            }
            String name = BleRules.name(function, ui.lang);
            LinearLayout item = ui.column();
            item.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            item.setBackground(ui.pressable(ui.rounded(back, 16)));
            item.addView(ui.label(name, 16, ink, true));
            item.addView(ui.label(traits(function), 14, soft, false), ui.below(1));
            item.addView(ui.mono(BleRules.shortOf(function.id), 12, soft), ui.below(3));
            item.setSelected(chosen);
            ui.makeButton(item, name + ", " + traits(function), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    draft.target = function.target;
                    drawWhere();
                    drawRead(null);
                }
            });
            whereBox.addView(item, ui.below(8));
        }
    }

    private String traits(BleRules.Function function) {
        String text = s(R.string.rem_unconfirmed);
        if (function.can(BleRules.WRITE)) {
            text = s(R.string.rem_confirms);
        }
        if (function.can(BleRules.READ)) {
            text = text + ", " + s(R.string.rem_readable);
        }
        return text;
    }

    private void drawNetwork() {
        whereBox.removeAllViews();
        whereBox.addView(ui.label(s(R.string.rem_way), 16, Ui.TEXT, true));
        whereBox.addView(ui.segments(null, new String[] {"Web", "TCP", "UDP"}, way, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int chosen) {
                    keep();
                    way = chosen;
                    drawNetwork();
                }
            }), ui.below(8));
        portField = ui.field("80", port);
        portField.setInputType(InputType.TYPE_CLASS_NUMBER);
        addField(whereBox, s(R.string.rem_port), portField, 14);
        pathField = null;
        if (WAYS[way] == NetCommand.Way.WEB) {
            pathField = ui.field("/relay/0?turn=on", path);
            pathField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            addField(whereBox, s(R.string.rem_path), pathField, 12);
            whereBox.addView(ui.segments(null, METHODS, method, false, new Ui.Choice() {
                @Override
                public void onChosen(int chosen) {
                    method = chosen;
                }
            }), ui.below(12));
            whereBox.addView(ui.label(s(R.string.rem_body), 14, Ui.SOFT, false), ui.below(10));
        }
    }

    // ---------------------------------------------------------------- codice

    private void showHint() {
        if (draft.text) {
            codeField.setHint(s(R.string.rem_text_hint));
        } else {
            codeField.setHint("7E 00 04 01");
        }
    }

    /** Cambiando forma il codice già scritto si riscrive nell'altra, se si capisce. */
    private void changeForm(boolean text) {
        typed = codeField.getText().toString();
        byte[] code = RemoteButton.read(typed, draft.text);
        draft.text = text;
        if (code != null) {
            typed = RemoteButton.write(code, text);
            codeField.setText(typed);
        }
        showHint();
    }

    /** value: ciò che si è appena letto, null se non si è letto nulla. */
    private void drawRead(final byte[] value) {
        valueBox.removeAllViews();
        BleRules.Function chosen = null;
        for (BleRules.Function function : functions()) {
            if (function.target.equals(draft.target)) {
                chosen = function;
            }
        }
        if (chosen == null || !chosen.can(BleRules.READ)) {
            return;
        }
        final BleRules.Function function = chosen;
        if (value != null) {
            TextView now = ui.label(s(R.string.rem_value, RemotePages.textOf(value)), 16,
                Ui.TEXT, true);
            now.setTextIsSelectable(true);
            valueBox.addView(now, ui.below(12));
            valueBox.addView(ui.secondary(0, s(R.string.rem_use), new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    typed = RemoteButton.write(value, draft.text);
                    codeField.setText(typed);
                }
            }), ui.below(8));
        }
        valueBox.addView(ui.secondary(R.drawable.ic_search, s(R.string.rem_read),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    remote.say("");
                    if (remote.link() != null) {
                        remote.link().read(function);
                    }
                }
            }), ui.below(12));
    }

    void onValue(byte[] value) {
        if (valueBox != null) {
            drawRead(value);
        }
    }

    /** Le funzioni arrivano dopo il collegamento: i campi dove si scrive non si toccano. */
    void onState() {
        if (whereBox != null && !remote.isNetwork()) {
            drawFunctions();
            drawRead(null);
        }
        if (remote.link() != null && !remote.link().open
                && remote.link().state != RemoteLink.State.CONNECTING) {
            remote.say(s(R.string.rem_lost));
        }
    }

    // ---------------------------------------------------------------- salvare

    /** Prende ciò che è scritto nei campi: un ridisegno non deve cancellarlo. */
    private void keep() {
        if (nameField == null) {
            return;
        }
        draft.name = nameField.getText().toString();
        typed = codeField.getText().toString();
        if (portField != null) {
            port = portField.getText().toString().trim();
        }
        if (pathField != null) {
            path = pathField.getText().toString().trim();
        }
    }

    /** Vero se il pulsante si può provare; con il nome, anche salvare. Altrimenti dice perché. */
    private boolean check(boolean named) {
        keep();
        String problem = null;
        byte[] code = RemoteButton.read(typed, draft.text);
        boolean web = remote.isNetwork() && WAYS[way] == NetCommand.Way.WEB;
        if (remote.isNetwork()) {
            problem = checkNetwork();
        } else if (draft.target.isEmpty()) {
            problem = s(R.string.rem_need_function);
        }
        if (problem == null && code == null && draft.text) {
            problem = s(R.string.rem_bad_text);
        } else if (problem == null && code == null) {
            problem = s(R.string.rem_bad_hex);
        } else if (problem == null && code.length == 0 && !web) {
            problem = s(R.string.rem_need_code);
        }
        if (problem == null && named && RemoteButton.shorten(draft.name).isEmpty()) {
            problem = s(R.string.rem_need_name);
        }
        if (problem != null) {
            remote.say(problem);
            return false;
        }
        draft.code = code;
        ui.hideKeyboard(codeField);
        return true;
    }

    private String checkNetwork() {
        int number = 0;
        if (port.matches("[0-9]{1,5}")) {
            number = Integer.parseInt(port);
        }
        NetCommand command = new NetCommand(WAYS[way], number, METHODS[method], path);
        draft.target = command.target();
        return command.problem(ui.lang);
    }

    private void save() {
        draft.name = RemoteButton.shorten(draft.name);
        if (index >= 0) {
            // Le sequenze lo chiamano per nome: un nome nuovo lo segue anche lì
            String old = remote.buttons().get(index).name;
            for (RemoteButton other : remote.buttons()) {
                for (int step = 0; step < other.steps.size(); step++) {
                    if (other.steps.get(step).equals(old)) {
                        other.steps.set(step, draft.name);
                    }
                }
            }
            Timers.rename(host, remote.key(), old, remote.key(), draft.name);
            remote.buttons().set(index, draft);
        } else if (remote.buttons().size() >= RemoteButton.MAX_BUTTONS) {
            remote.say(s(R.string.rem_full, RemoteButton.MAX_BUTTONS));
            return;
        } else {
            remote.buttons().add(draft);
        }
        close();
    }

    private void close() {
        remote.saveButtons();
        ui.hideKeyboard(codeField);
        nameField = null;
        host.onBackPressed();
    }
}
