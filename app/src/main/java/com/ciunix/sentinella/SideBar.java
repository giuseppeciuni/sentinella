package com.ciunix.sentinella;

import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * La barra laterale: sempre visibile, stretta, con le sezioni e il numero di cose da guardare.
 * Il pulsante in cima la apre larga, sopra la pagina, con i nomi per esteso. Dove lo schermo è
 * stretto o i caratteri sono grandi quella stretta non c'è, e si apre dalla barra in alto.
 */
class SideBar {

    /** Larghezza della barra stretta: serve a chi calcola lo spazio della pagina. */
    static final int NARROW_DP = 64;
    private static final int WIDE_DP = 300;
    /** Sotto questa larghezza, corretta per i caratteri, la barra stretta ruberebbe troppo. */
    private static final int ROOMY_DP = 360;
    /** I nomi sotto le icone crescono con i caratteri del telefono, ma solo fin qui. */
    private static final float NAME_DP = 10.5f;
    private static final float NAME_GROWTH = 1.15f;
    private static final long OPEN_MS = 200L;
    private static final long CLOSE_MS = 160L;
    /** Rosso del numero sul fondo scuro: quello della carta lì si spegne. */
    private static final int ALERT_ON_NIGHT = 0xFFE5483D;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final MainActivity host;
    private final Ui ui;
    private final ScrollView narrow;
    private final ScrollView wide;
    private final View scrim;
    private boolean open = false;

    SideBar(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
        narrow = new ScrollView(host);
        narrow.setFillViewport(true);
        narrow.setVerticalScrollBarEnabled(false);
        narrow.setBackgroundColor(Ui.NIGHT);
        scrim = new View(host);
        scrim.setBackgroundColor(0x99061815);
        scrim.setVisibility(View.GONE);
        ui.makeButton(scrim, host.getString(R.string.menu_close), new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                setOpen(false);
            }
        });
        wide = new ScrollView(host);
        wide.setFillViewport(true);
        wide.setVerticalScrollBarEnabled(false);
        wide.setBackgroundColor(Ui.NIGHT);
        wide.setVisibility(View.GONE);
        // Chi tocca il menu non deve toccare ciò che c'è sotto
        wide.setClickable(true);
    }

    /** La barra stretta, da mettere accanto alla pagina. */
    View narrow() {
        return narrow;
    }

    /** La barra larga e il velo, da mettere sopra tutto. */
    void addOver(FrameLayout frame) {
        frame.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));
        frame.addView(wide, new FrameLayout.LayoutParams(ui.dp(WIDE_DP), MATCH));
    }

    /** Vero se sullo schermo c'è posto per la barra stretta. */
    boolean hasRoom() {
        Configuration configuration = host.getResources().getConfiguration();
        return configuration.screenWidthDp / configuration.fontScale >= ROOMY_DP;
    }

    /** Vero se la barra stretta si vede adesso. */
    boolean isShown() {
        return narrow.getVisibility() == View.VISIBLE;
    }

    boolean isOpen() {
        return open;
    }

    /** Apre o chiude la barra larga, scivolando come il menu di prima. */
    void setOpen(boolean wanted) {
        if (wanted == open) {
            return;
        }
        open = wanted;
        // Sugli schermi stretti un po' di velo resta a vista: si capisce che si può tornare
        int width = Math.min(WIDE_DP, host.getResources().getConfiguration().screenWidthDp - 48);
        wide.getLayoutParams().width = ui.dp(width);
        final float hidden = -ui.dp(width);
        if (open) {
            fillWide();
            wide.setVisibility(View.VISIBLE);
            wide.setTranslationX(hidden);
            wide.animate().translationX(0).setDuration(OPEN_MS).withEndAction(null).start();
            scrim.setVisibility(View.VISIBLE);
            scrim.setAlpha(0);
            scrim.animate().alpha(1).setDuration(OPEN_MS).withEndAction(null).start();
            return;
        }
        scrim.animate().alpha(0).setDuration(CLOSE_MS).withEndAction(null).start();
        wide.animate().translationX(hidden).setDuration(CLOSE_MS).withEndAction(new Runnable() {
            @Override
            public void run() {
                // Riaperta nel frattempo: resta dov'è
                if (!open) {
                    wide.setVisibility(View.GONE);
                    scrim.setVisibility(View.GONE);
                }
            }
        }).start();
    }

    /** Ridisegna la barra. visible: falso dove la pagina vuole tutto lo schermo. */
    void render(boolean visible) {
        narrow.setVisibility(View.GONE);
        if (visible && hasRoom()) {
            narrow.setVisibility(View.VISIBLE);
        }
        narrow.removeAllViews();
        LinearLayout list = ui.column();
        list.setGravity(Gravity.CENTER_HORIZONTAL);
        list.setPadding(0, ui.dp(4), 0, ui.dp(8));
        list.addView(ui.iconButton(R.drawable.ic_menu, host.getString(R.string.menu_open),
            Ui.NIGHT_TEXT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    setOpen(true);
                }
            }), new LinearLayout.LayoutParams(ui.dp(48), ui.dp(48)));
        for (Section section : Section.values()) {
            boolean current = isCurrent(section);
            LinearLayout.LayoutParams params = ui.below(6);
            params.leftMargin = ui.dp(4);
            params.rightMargin = ui.dp(4);
            list.addView(item(section, current), params);
        }
        list.addView(new View(host), new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        boolean settings = MainActivity.PAGE_SETTINGS.equals(host.currentPage());
        FrameLayout gear = pill(R.drawable.ic_gear, settings, 0, 0);
        gear.setMinimumHeight(ui.dp(48));
        ui.makeButton(gear, host.getString(R.string.menu_settings),
            open(MainActivity.PAGE_SETTINGS));
        gear.setSelected(settings);
        LinearLayout.LayoutParams bottom = new LinearLayout.LayoutParams(ui.dp(56), ui.dp(48));
        bottom.topMargin = ui.dp(12);
        list.addView(gear, bottom);
        narrow.addView(list, new ViewGroup.LayoutParams(MATCH, WRAP));
        if (open) {
            fillWide();
        }
    }

    /** Una voce della barra stretta: icona nella sua pillola, numero, nome piccolo. */
    private LinearLayout item(Section section, boolean current) {
        LinearLayout item = ui.column();
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setMinimumHeight(ui.dp(56));
        item.setPadding(0, ui.dp(2), 0, ui.dp(4));
        int count = host.overview().watch(section).size();
        item.addView(pill(iconOf(section), current, count, host.overview().ink(section)),
            new LinearLayout.LayoutParams(ui.dp(56), ui.dp(32)));
        int ink = Ui.NIGHT_SOFT;
        if (current) {
            ink = Ui.MINT;
        }
        TextView name = ui.lines(ui.label(host.nameOf(section), 10, ink, current), 1);
        name.setGravity(Gravity.CENTER);
        name.setIncludeFontPadding(false);
        // I caratteri grandi farebbero uscire i nomi dalla barra: l'icona e la voce restano
        float scale = Math.min(NAME_GROWTH,
            host.getResources().getConfiguration().fontScale);
        float size = NAME_DP * Math.max(1.0f, scale);
        name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        name.setAutoSizeTextTypeUniformWithConfiguration(7, Math.round(size), 1,
            TypedValue.COMPLEX_UNIT_DIP);
        item.addView(name, ui.below(4));
        item.setSelected(current);
        ui.makeButton(item, said(section), choose(section));
        return item;
    }

    /**
     * Icona dentro la pillola che si accende quando ci si è, con il numero in alto a destra.
     * count 0: niente numero.
     */
    private FrameLayout pill(int icon, boolean lit, int count, int countInk) {
        FrameLayout box = new FrameLayout(host);
        box.setClipChildren(false);
        int ink = Ui.NIGHT_SOFT;
        View back = new View(host);
        if (lit) {
            ink = Ui.NIGHT;
            back.setBackground(ui.rounded(Ui.MINT, 16));
        }
        box.addView(back, new FrameLayout.LayoutParams(ui.dp(52), ui.dp(32), Gravity.CENTER));
        box.addView(ui.icon(icon, ink, 24), new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24),
            Gravity.CENTER));
        if (count > 0) {
            TextView number = number(count, countInk);
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(WRAP, ui.dp(20),
                Gravity.CENTER_HORIZONTAL | Gravity.TOP);
            // Tutto dentro la pillola: ciò che esce dalla voce verrebbe tagliato
            corner.leftMargin = ui.dp(16);
            box.addView(number, corner);
        }
        return box;
    }

    /** Numero di cose da guardare, rosso o ambra, ben staccato dal fondo scuro. */
    private TextView number(int count, int ink) {
        int back = Ui.WARN_GLOW;
        int text = Ui.NIGHT;
        if (ink == Ui.ALERT) {
            back = ALERT_ON_NIGHT;
            text = Ui.WHITE;
        }
        TextView number = ui.label(String.valueOf(count), 11, text, true);
        number.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        number.setGravity(Gravity.CENTER);
        number.setIncludeFontPadding(false);
        GradientDrawable shape = ui.rounded(back, 10);
        shape.setStroke(ui.dp(2), Ui.NIGHT);
        number.setBackground(shape);
        number.setMinWidth(ui.dp(20));
        number.setPadding(ui.dp(5), 0, ui.dp(5), 0);
        number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return number;
    }

    /** Cose da guardare in tutte le sezioni. */
    private int total() {
        int count = 0;
        for (Section section : Section.values()) {
            count = count + host.overview().watch(section).size();
        }
        return count;
    }

    /** Colore del numero complessivo: rosso se una sezione ha un sospetto. */
    private int totalInk() {
        for (Section section : Section.values()) {
            if (!host.overview().watch(section).isEmpty()
                    && host.overview().ink(section) == Ui.ALERT) {
                return Ui.ALERT;
            }
        }
        return Ui.WARN;
    }

    /**
     * Il pulsante del menu per la barra in alto, dove la barra stretta non c'è: porta il numero
     * delle cose da guardare, che altrimenti non si vedrebbero da nessuna parte.
     */
    FrameLayout menuButton(int ink, boolean night) {
        int count = total();
        String said = host.getString(R.string.menu_open);
        if (count > 0) {
            said = host.getString(R.string.side_to_look_at, said, count);
        }
        FrameLayout button = ui.iconButton(R.drawable.ic_menu, said, ink,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    setOpen(true);
                }
            });
        button.setClipChildren(false);
        if (count > 0) {
            int countInk = totalInk();
            TextView number;
            if (night) {
                number = number(count, countInk);
            } else {
                number = ui.label(String.valueOf(count), 11, Ui.WHITE, true);
                number.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
                number.setGravity(Gravity.CENTER);
                number.setIncludeFontPadding(false);
                GradientDrawable shape = ui.rounded(countInk, 10);
                shape.setStroke(ui.dp(2), Ui.PAGE);
                number.setBackground(shape);
                number.setMinWidth(ui.dp(20));
                number.setPadding(ui.dp(5), 0, ui.dp(5), 0);
                number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(WRAP, ui.dp(20),
                Gravity.END | Gravity.TOP);
            corner.topMargin = ui.dp(2);
            button.addView(number, corner);
        }
        return button;
    }

    /**
     * Vero per la sezione in cui ci si trova. Su «Impostazioni» e «Controllo continuo» è accesa
     * la loro voce, e nessuna sezione: due voci accese direbbero due posti.
     */
    private boolean isCurrent(Section section) {
        String page = host.currentPage();
        if (MainActivity.PAGE_SETTINGS.equals(page) || MainActivity.PAGE_GUARD.equals(page)) {
            return false;
        }
        return section == host.section();
    }

    private String said(Section section) {
        int count = host.overview().watch(section).size();
        if (count == 0) {
            return host.nameOf(section);
        }
        return host.getString(R.string.side_to_look_at, host.nameOf(section), count);
    }

    static int iconOf(Section section) {
        switch (section) {
            case WIFI:
                return R.drawable.ic_wifi;
            case BLUETOOTH:
                return R.drawable.ic_bluetooth;
            case TRACKERS:
                return R.drawable.ic_tag;
            case ROOM:
                return R.drawable.ic_lens;
            case GUIDE:
                return R.drawable.ic_guide;
            default:
                return R.drawable.ic_scan;
        }
    }

    private View.OnClickListener choose(final Section section) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                setOpen(false);
                host.goTo(section);
            }
        };
    }

    private View.OnClickListener open(final String page) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                setOpen(false);
                if (!page.equals(host.currentPage())) {
                    host.open(page);
                }
            }
        };
    }

    // ---------------------------------------------------------------- barra larga

    private void fillWide() {
        wide.removeAllViews();
        LinearLayout list = ui.column();
        list.setPadding(ui.dp(12), ui.dp(16), ui.dp(12), ui.dp(16));
        list.addView(head());
        for (Section section : Section.values()) {
            int count = host.overview().watch(section).size();
            LinearLayout item = wideItem(iconOf(section), host.nameOf(section),
                isCurrent(section), choose(section));
            if (count > 0) {
                TextView number = number(count, host.overview().ink(section));
                number.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                number.setMinWidth(ui.dp(26));
                item.addView(number, new LinearLayout.LayoutParams(WRAP, ui.dp(24)));
            }
            item.setContentDescription(said(section));
            list.addView(item, ui.below(2));
        }
        View line = new View(host);
        line.setBackgroundColor(Ui.NIGHT_LINE);
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(MATCH, ui.dp(1));
        thin.setMargins(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        list.addView(line, thin);
        boolean guardOn = GuardService.isEnabled(host);
        String guard = host.getString(R.string.guard_off_short);
        int guardInk = Ui.NIGHT_SOFT;
        if (guardOn) {
            guard = host.getString(R.string.guard_on_short);
            guardInk = Ui.MINT;
        }
        String guardName = host.getString(R.string.menu_guard);
        LinearLayout guardItem = wideItem(R.drawable.ic_guard, guardName,
            MainActivity.PAGE_GUARD.equals(host.currentPage()), open(MainActivity.PAGE_GUARD));
        guardItem.addView(ui.label(guard, 14, guardInk, guardOn), ui.beside(8));
        guardItem.setContentDescription(guardName + ", " + guard);
        list.addView(guardItem, ui.below(2));
        list.addView(wideItem(R.drawable.ic_gear, host.getString(R.string.menu_settings),
            MainActivity.PAGE_SETTINGS.equals(host.currentPage()),
            open(MainActivity.PAGE_SETTINGS)), ui.below(2));
        list.addView(new View(host), new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        list.addView(host.modeSwitch(true), ui.below(20));
        wide.addView(list, new ViewGroup.LayoutParams(MATCH, WRAP));
    }

    /** Il marchio, il nome dell'app e la rete a cui è collegato il telefono. */
    private LinearLayout head() {
        LinearLayout head = ui.line();
        head.setPadding(ui.dp(6), 0, ui.dp(6), ui.dp(14));
        head.addView(ui.badge(R.drawable.ic_shield, Ui.NIGHT, Ui.MINT, 44, ""));
        LinearLayout names = ui.column();
        names.addView(ui.lines(ui.label(host.getString(R.string.app_name), 20, Ui.NIGHT_TEXT,
            true), 1));
        Census.Net net = Inspector.shownNet(host);
        if (net != null && !net.name.isEmpty()) {
            LinearLayout network = ui.line();
            network.addView(ui.icon(R.drawable.ic_wifi, Ui.NIGHT_SOFT, 14));
            network.addView(ui.lines(ui.label(net.name, 14, Ui.NIGHT_SOFT, false), 1),
                ui.rest(5));
            names.addView(network, ui.below(2));
        }
        head.addView(names, ui.rest(12));
        // Il nome dell'app e la rete si leggono insieme
        head.setFocusable(true);
        return head;
    }

    private LinearLayout wideItem(int icon, String name, boolean current,
                                  View.OnClickListener listener) {
        int ink = Ui.NIGHT_TEXT;
        int back = Ui.NIGHT;
        int iconInk = Ui.NIGHT_SOFT;
        if (current) {
            ink = Ui.MINT;
            back = Ui.NIGHT_RAISED;
            iconInk = Ui.MINT;
        }
        LinearLayout item = ui.line();
        item.setMinimumHeight(ui.dp(52));
        item.setPadding(ui.dp(14), ui.dp(6), ui.dp(12), ui.dp(6));
        item.setBackground(ui.pressable(ui.rounded(back, 26)));
        item.addView(ui.icon(icon, iconInk, 24));
        item.addView(ui.lines(ui.label(name, 16, ink, current), 2), ui.rest(16));
        ui.makeButton(item, name, listener);
        item.setSelected(current);
        return item;
    }
}
