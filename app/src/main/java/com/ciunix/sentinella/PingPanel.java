package com.ciunix.sentinella;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * «Ping» di un dispositivo della rete: una domanda al secondo finché la pagina è aperta, il tempo
 * dell'ultima risposta in grande, l'ultimo minuto disegnato e che cosa vuol dire. Il beep a ogni
 * risposta serve a chi stacca le spine e non guarda lo schermo: quando tace, probabilmente era la
 * sua.
 */
class PingPanel implements Inspector.PingWatcher {

    private final MainActivity host;
    private final Ui ui;
    private String ip = "";
    private Ping series = new Ping();
    private boolean running = false;
    /** Vero se la serie è finita perché il telefono non è nella rete dell'apparecchio. */
    private boolean lost = false;
    /** Spento finché la persona non lo chiede: un suono può tradire chi cerca. */
    private boolean beeps = false;

    private TextView last = null;
    private TextView numbers = null;
    private TextView title = null;
    private TextView text = null;
    private PingView strip = null;
    private LinearLayout foot = null;

    PingPanel(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    /** Aggiunge il pannello alla pagina; una serie già in corso verso lo stesso ip continua. */
    void addTo(LinearLayout page, String newIp) {
        LinearLayout night = ui.night();
        night.setPadding(ui.dp(18), ui.dp(16), ui.dp(18), ui.dp(16));
        last = ui.label("", 40, Ui.NIGHT_TEXT, true);
        night.addView(last);
        strip = new PingView(host, ui);
        night.addView(strip, host.sized(72, 10));
        numbers = ui.mono("", 13, Ui.NIGHT_SOFT);
        night.addView(numbers, ui.below(12));
        page.addView(night, ui.below(12));
        LinearLayout words = ui.column();
        title = ui.label("", 20, Ui.TEXT, true);
        words.addView(title);
        text = ui.label("", 16, Ui.TEXT, false);
        words.addView(text, ui.below(4));
        words.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(words, ui.below(16));
        int selected = 1;
        if (beeps) {
            selected = 0;
        }
        page.addView(ui.segments(new int[] {R.drawable.ic_volume, R.drawable.ic_volume_off},
            new String[] {s(R.string.ping_beep), s(R.string.ping_silent)}, selected, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    setBeeps(index == 0);
                }
            }), ui.below(20));
        page.addView(ui.label(s(R.string.ping_beep_note), 14, Ui.SOFT, false), ui.below(8));
        foot = ui.column();
        page.addView(foot, ui.below(16));
        if (!newIp.equals(ip)) {
            ip = newIp;
            start();
        } else if (!running && series.getSent() == 0 && !lost) {
            start();
        } else {
            fill();
            fillFoot();
        }
    }

    /** La prossima volta si riparte da zero: un'altra cosa, o la pagina aperta di nuovo. */
    void reset() {
        leave();
        ip = "";
        series = new Ping();
        lost = false;
    }

    /** La pagina non si vede più: si smette di chiedere, ciò che si è visto resta. */
    void leave() {
        if (running) {
            running = false;
            Inspector.stopPing();
        }
    }

    private void start() {
        series = new Ping();
        lost = false;
        running = true;
        fill();
        fillFoot();
        Inspector.ping(host, ip, this);
    }

    private void setBeeps(boolean on) {
        beeps = on;
        if (!on) {
            return;
        }
        // Chi chiede un beep qui vuole sentirlo, anche se aveva spento i suoni dell'app
        Beeper.setOn(host, true);
        if (Beeper.isPhoneSilent(host)) {
            host.toast(s(R.string.sounds_phone_silent));
        }
    }

    // ---------------------------------------------------------------- risposte

    @Override
    public void onAnswer(double ms) {
        if (!running) {
            return;
        }
        series.add(ms);
        if (beeps && ms >= 0) {
            host.beeper().tick(0.5);
        }
        fill();
    }

    @Override
    public void onLost() {
        if (!running) {
            return;
        }
        running = false;
        lost = true;
        fill();
        fillFoot();
    }

    // ---------------------------------------------------------------- disegno

    private void fill() {
        if (strip == null) {
            return;
        }
        String now = Ping.time(series.last(), ui.lang);
        if (now.isEmpty()) {
            now = "–";
        }
        put(last, now);
        strip.show(series.times());
        strip.setKeepScreenOn(running);
        String line = s(R.string.ping_answers, series.getAnswered(), series.getSent());
        if (series.getAnswered() > 0) {
            line = line + "\n" + s(R.string.ping_numbers, Ping.time(series.average(), ui.lang),
                Ping.time(series.getLeast(), ui.lang), Ping.time(series.getMost(), ui.lang));
        }
        put(numbers, line);
        if (lost) {
            put(title, s(R.string.ping_lost));
            put(text, s(R.string.ping_lost_text));
        } else {
            put(title, series.title(ui.lang));
            put(text, series.explain(ui.lang));
        }
    }

    /** Solo se cambia: riscriverlo uguale lo farebbe ripetere a chi ascolta lo schermo. */
    private static void put(TextView view, String text) {
        if (!text.contentEquals(view.getText())) {
            view.setText(text);
        }
    }

    private void fillFoot() {
        if (foot == null) {
            return;
        }
        foot.removeAllViews();
        if (running) {
            foot.addView(ui.secondary(R.drawable.ic_pause, s(R.string.action_stop),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        leave();
                        fill();
                        fillFoot();
                    }
                }));
            return;
        }
        foot.addView(ui.secondary(R.drawable.ic_refresh, s(R.string.ping_again),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    start();
                }
            }));
    }
}
