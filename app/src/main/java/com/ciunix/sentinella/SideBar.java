package com.ciunix.sentinella;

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
        return host.getResources().getConfiguration().screenWidthDp
            / host.getResources().getConfiguration().fontScale >= ROOMY_DP;
    }

    boolean isOpen() {
        return open;
    }

    void setOpen(boolean wanted) {
        open = wanted;
        int visibility = View.GONE;
        if (open) {
            fillWide();
            visibility = View.VISIBLE;
        }
        wide.setVisibility(visibility);
        scrim.setVisibility(visibility);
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
        list.setPadding(0, ui.dp(8), 0, ui.dp(8));
        list.addView(ui.iconButton(R.drawable.ic_menu, host.getString(R.string.menu_open),
            Ui.NIGHT_TEXT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    setOpen(true);
                }
            }));
        for (final Section section : Section.values()) {
            LinearLayout item = ui.column();
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(ui.dp(58));
            boolean current = section == host.section();
            int ink = Ui.NIGHT_SOFT;
            if (current) {
                ink = Ui.MINT;
                item.setBackground(ui.rounded(Ui.NIGHT_RAISED, 16));
            }
            item.addView(badge(section, ink));
            TextView name = ui.lines(ui.label(host.nameOf(section), 10, ink, current), 1);
            name.setGravity(Gravity.CENTER);
            item.addView(name, ui.below(3));
            item.setSelected(current);
            ui.makeButton(item, said(section), choose(section));
            LinearLayout.LayoutParams params = ui.below(4);
            params.leftMargin = ui.dp(4);
            params.rightMargin = ui.dp(4);
            list.addView(item, params);
        }
        list.addView(new View(host), new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        list.addView(ui.iconButton(R.drawable.ic_gear, host.getString(R.string.menu_settings),
            Ui.NIGHT_SOFT, open(MainActivity.PAGE_SETTINGS)));
        narrow.addView(list, new ViewGroup.LayoutParams(MATCH, WRAP));
        if (open) {
            fillWide();
        }
    }

    /** Icona di una sezione, con il numero di cose da guardare. */
    private FrameLayout badge(Section section, int ink) {
        FrameLayout box = new FrameLayout(host);
        box.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(40), ui.dp(26)));
        box.addView(ui.icon(iconOf(section), ink, 24), new FrameLayout.LayoutParams(ui.dp(24),
            ui.dp(24), Gravity.CENTER));
        int count = host.overview().watch(section).size();
        if (count > 0) {
            TextView number = ui.label(String.valueOf(count), 11, Ui.WHITE, true);
            number.setGravity(Gravity.CENTER);
            number.setBackground(ui.rounded(host.overview().ink(section), 9));
            number.setMinWidth(ui.dp(18));
            box.addView(number, new FrameLayout.LayoutParams(WRAP, ui.dp(18),
                Gravity.END | Gravity.TOP));
        }
        return box;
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
                host.open(page);
            }
        };
    }

    private void fillWide() {
        wide.removeAllViews();
        LinearLayout list = ui.column();
        list.setPadding(ui.dp(12), ui.dp(24), ui.dp(12), ui.dp(16));
        list.addView(ui.label(host.getString(R.string.app_name), 21, Ui.NIGHT_TEXT, true));
        for (Section section : Section.values()) {
            String note = "";
            int count = host.overview().watch(section).size();
            if (count > 0) {
                note = String.valueOf(count);
            }
            addWide(list, iconOf(section), host.nameOf(section), note,
                section == host.section(), choose(section));
        }
        String guard = host.getString(R.string.guard_off_short);
        if (GuardService.isEnabled(host)) {
            guard = host.getString(R.string.guard_on_short);
        }
        addWide(list, R.drawable.ic_guard, host.getString(R.string.menu_guard), guard, false,
            open(MainActivity.PAGE_GUARD));
        addWide(list, R.drawable.ic_gear, host.getString(R.string.menu_settings), "", false,
            open(MainActivity.PAGE_SETTINGS));
        list.addView(new View(host), new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        list.addView(host.modeSwitch(true), ui.below(16));
        wide.addView(list, new ViewGroup.LayoutParams(MATCH, WRAP));
    }

    private void addWide(LinearLayout list, int icon, String name, String note, boolean current,
                         View.OnClickListener listener) {
        int ink = Ui.NIGHT_TEXT;
        int back = Ui.NIGHT;
        if (current) {
            ink = Ui.MINT;
            back = Ui.NIGHT_RAISED;
        }
        LinearLayout item = ui.line();
        item.setMinimumHeight(ui.dp(54));
        item.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        item.setBackground(ui.pressable(ui.rounded(back, 16)));
        item.addView(ui.icon(icon, ink, 25));
        item.addView(ui.label(name, 17, ink, current), ui.rest(16));
        if (!note.isEmpty()) {
            item.addView(ui.label(note, 14, Ui.NIGHT_SOFT, false));
        }
        ui.makeButton(item, name + " " + note, listener);
        list.addView(item, ui.below(2));
    }
}
