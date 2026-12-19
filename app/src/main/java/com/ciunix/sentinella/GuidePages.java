package com.ciunix.sentinella;

import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * La sezione Guida: l'indice dei capitoli, un capitolo, e che cosa fare con una cosa trovata.
 * I testi stanno tutti in Guide e in Advice; qui si dispongono.
 */
class GuidePages {

    // Intent.ACTION_DIAL: apre il telefono con il numero scritto; la chiamata la avvia la persona
    private static final String DIAL = "android.intent.action.DIAL";
    private static final String EMERGENCY = "112";

    private final MainActivity host;
    private final Ui ui;
    private Guide.Topic topic = Guide.Topic.START;
    /** La cosa trovata di cui si vogliono i passi, oppure null se si legge un capitolo. */
    private Verdict.Finding found = null;

    GuidePages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    void setTopic(Guide.Topic wanted) {
        topic = wanted;
        found = null;
    }

    void setFound(Verdict.Finding finding) {
        found = finding;
    }

    /** Titolo del capitolo aperto, per la barra in alto. */
    String chapterTitle() {
        if (found != null) {
            return found.name;
        }
        return Guide.title(topic, ui.lang);
    }

    private String s(int id) {
        return host.getString(id);
    }

    // ---------------------------------------------------------------- indice

    void renderIndex() {
        LinearLayout root = host.root();
        for (Guide.Topic item : Guide.order()) {
            if (item == Guide.Topic.FOUND) {
                root.addView(urgent(item), ui.below(4));
                continue;
            }
            if (item == Guide.Topic.WIFI) {
                root.addView(heading(s(R.string.guida_sections)), ui.below(22));
            } else if (item == Guide.Topic.LIMITS) {
                root.addView(heading(s(R.string.guida_more)), ui.below(22));
            }
            int gap = 10;
            if (item == Guide.Topic.START) {
                gap = 12;
            }
            root.addView(chapterRow(item), ui.below(gap));
        }
    }

    /** «Se trovi qualcosa», in evidenza: chi ha paura deve trovarlo senza cercarlo. */
    private LinearLayout urgent(final Guide.Topic item) {
        LinearLayout texts = ui.column();
        String title = Guide.title(item, ui.lang);
        String promise = Guide.promise(item, ui.lang);
        texts.addView(ui.lines(ui.label(title, 19, Ui.TEXT, true), 2));
        texts.addView(ui.label(promise, 15, Ui.SOFT, false), ui.below(2));
        LinearLayout box = ui.actionRow(ui.badge(iconOf(item), Ui.WHITE, Ui.ALERT, 48, ""),
            texts, null, Ui.ALERT_TINT);
        ui.makeButton(box, title + ". " + promise, open(item));
        return box;
    }

    private LinearLayout chapterRow(Guide.Topic item) {
        String title = Guide.title(item, ui.lang);
        String promise = Guide.promise(item, ui.lang);
        LinearLayout texts = host.rows().texts(title, promise, "");
        return host.rows().row(ui.badge(iconOf(item), Ui.BRAND, Ui.BRAND_TINT, 44, ""), texts,
            title, title + ". " + promise, open(item), null);
    }

    private View.OnClickListener open(final Guide.Topic item) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.openGuide(item);
            }
        };
    }

    /** Il disegno di un capitolo: quello della sua sezione nella barra laterale, se ne ha una. */
    private static int iconOf(Guide.Topic item) {
        switch (item) {
            case FOUND:
                return R.drawable.ic_alert;
            case START:
                return R.drawable.ic_guide;
            case RADAR:
                return R.drawable.ic_locate;
            case LIMITS:
                return R.drawable.ic_eye_off;
            case WATCH:
                return R.drawable.ic_guard;
            case HISTORY:
                return R.drawable.ic_clock;
            case DATA:
                return R.drawable.ic_shield;
            default:
                return SideBar.iconOf(Guide.sectionOf(item));
        }
    }

    private TextView heading(String text) {
        return ui.label(text, 16, Ui.SOFT, true);
    }

    // ---------------------------------------------------------------- capitolo

    void renderChapter() {
        if (found != null) {
            renderFound();
            return;
        }
        LinearLayout root = host.root();
        root.addView(ui.label(Guide.intro(topic, ui.lang), 16, Ui.SOFT, false), ui.below(4));
        if (topic == Guide.Topic.RADAR) {
            root.addView(example(), ui.below(14));
        }
        // Il 112 a portata di dito solo dove si dice che cosa fare se si trova qualcosa
        boolean dialShown = topic != Guide.Topic.FOUND;
        for (Guide.Part part : Guide.parts(topic, ui.lang)) {
            root.addView(heading(part.heading), ui.below(22));
            LinearLayout box = ui.card();
            dialShown = addSteps(box, part.steps, Ui.BRAND, part.tutorial, dialShown);
            root.addView(box, ui.below(8));
        }
        final Section section = Guide.sectionOf(topic);
        int gap = 22;
        if (section != null) {
            root.addView(ui.primary(SideBar.iconOf(section),
                host.getString(R.string.guida_go, host.nameOf(section)),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.goTo(section);
                    }
                }), ui.below(gap));
            gap = 10;
        }
        final Guide.Topic next = Guide.next(topic);
        if (next != null) {
            root.addView(ui.secondary(R.drawable.ic_chevron,
                host.getString(R.string.guida_next, Guide.title(next, ui.lang)),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        // Il capitolo dopo prende il posto di questo: «Indietro» torna all'indice
                        host.goTo(Section.GUIDE);
                        host.openGuide(next);
                    }
                }), ui.below(gap));
        }
    }

    /** Il radar d'esempio, segnato come tale: non sono segnali veri. */
    private LinearLayout example() {
        LinearLayout panel = ui.night();
        int pad = ui.dp(16);
        panel.setPadding(pad, pad, pad, pad);
        panel.addView(ui.label(s(R.string.guida_example), 14, Ui.MINT, true));
        RadarView radar = new RadarView(host, ui);
        radar.show(Guide.example(ui.lang));
        radar.setContentDescription(s(R.string.guida_example_said));
        panel.addView(radar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            ui.dp(250)));
        TextView caption = ui.label(s(R.string.radar_caption), 14, Ui.NIGHT_SOFT, false);
        caption.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.addView(caption, ui.below(6));
        return panel;
    }

    // ---------------------------------------------------------------- una cosa trovata

    /** Che cosa fare con una cosa trovata: il suo nome, i passi in ordine, nient'altro. */
    private void renderFound() {
        LinearLayout root = host.root();
        LinearLayout head = ui.line();
        head.addView(ui.badge(found, 56));
        LinearLayout texts = ui.column();
        String type = found.type;
        if (type.isEmpty()) {
            type = found.title;
        }
        if (!type.isEmpty() && !type.equals(found.name)) {
            texts.addView(ui.label(type, 17, Ui.TEXT, true));
        }
        texts.addView(ui.label(s(R.string.guida_found_lead), 15, Ui.SOFT, false));
        head.addView(texts, ui.rest(14));
        root.addView(head, ui.below(4));
        List<Advice.Step> steps = found.steps;
        if (steps.isEmpty()) {
            // Nulla di specifico da fare: restano le regole di sempre
            steps = Guide.parts(Guide.Topic.FOUND, ui.lang).get(0).steps;
        }
        LinearLayout box = ui.card();
        addSteps(box, steps, Ui.inkOf(found), true, false);
        root.addView(box, ui.below(14));
    }

    // ---------------------------------------------------------------- passi

    /**
     * Passi con il loro disegno; numbered: passi da fare in ordine. Se dialShown è falso, sotto
     * il primo passo che dice di chiamare il 112 c'è il pulsante che lo compone. Dice se il
     * pulsante c'è già.
     */
    private boolean addSteps(LinearLayout box, List<Advice.Step> steps, int ink,
                             boolean numbered, boolean dialShown) {
        boolean shown = dialShown;
        for (int index = 0; index < steps.size(); index++) {
            Advice.Step step = steps.get(index);
            LinearLayout line = ui.line();
            line.setGravity(Gravity.TOP);
            String mark = "";
            if (numbered && steps.size() > 1) {
                mark = String.valueOf(index + 1);
            }
            line.addView(ui.badge(iconOf(step.sign), ink, Ui.tintOf(ink), 46, mark));
            LinearLayout texts = ui.column();
            texts.addView(ui.label(step.title, 17, Ui.TEXT, true));
            texts.addView(ui.label(step.text, 15, Ui.SOFT, false), ui.below(2));
            if (!shown && step.sign == Advice.Sign.CALL
                && (step.title + step.text).contains(EMERGENCY)) {
                texts.addView(dialButton(), ui.below(10));
                texts.addView(ui.label(s(R.string.guida_dial_note), 13, Ui.SOFT, false),
                    ui.below(4));
                shown = true;
            }
            line.addView(texts, ui.rest(12));
            int gap = 18;
            if (index == 0) {
                gap = 0;
            }
            box.addView(line, ui.below(gap));
        }
        return shown;
    }

    private LinearLayout dialButton() {
        return ui.button(R.drawable.ic_call, s(R.string.guida_dial), Ui.ALERT, Ui.WHITE,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    dial();
                }
            });
    }

    /** Apre il telefono con il 112 già scritto: non chiama mai da sé. */
    private void dial() {
        try {
            host.startActivity(new Intent(DIAL, Uri.parse("tel:" + EMERGENCY)));
        } catch (RuntimeException error) {
            // Un tablet senza telefono non ha un'app che componga il numero
            host.toast(s(R.string.room_no_app));
        }
    }

    /** I disegni dei segni che usa solo la guida; gli altri li sceglie Ui. */
    private static int iconOf(Advice.Sign sign) {
        switch (sign) {
            case LOCATE:
                return R.drawable.ic_locate;
            case RADAR:
                return R.drawable.ic_scan;
            case WAVES:
                return R.drawable.ic_waves;
            case ROUTER:
                return R.drawable.ic_router;
            case GLOBE:
                return R.drawable.ic_globe;
            case SHIELD:
                return R.drawable.ic_shield;
            case CLOCK:
                return R.drawable.ic_clock;
            case BLUETOOTH:
                return R.drawable.ic_bluetooth;
            case VOLUME:
                return R.drawable.ic_volume;
            case GUARD:
                return R.drawable.ic_guard;
            case CHECKLIST:
                return R.drawable.ic_checklist;
            case LENS:
                return R.drawable.ic_lens;
            case TECHNICAL:
                return R.drawable.ic_technical;
            case HELP:
                return R.drawable.ic_help;
            case WIFI_TRAP:
                return R.drawable.ic_wifi_trap;
            case ALERT:
                return R.drawable.ic_alert;
            case REMOTE:
                return R.drawable.ic_remote;
            case KEY:
                return R.drawable.ic_key;
            default:
                return Ui.drawableOf(sign);
        }
    }
}
