package com.ciunix.sentinella;

import android.view.View;
import android.widget.LinearLayout;

import java.util.List;

/** La sezione Guida: l'indice dei capitoli, un capitolo, e che cosa fare con una cosa trovata. */
class GuidePages {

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

    void renderIndex() {
        for (final Guide.Topic item : Guide.Topic.values()) {
            LinearLayout texts = host.rows().texts(Guide.title(item, ui.lang), "", "");
            host.root().addView(host.rows().row(ui.badge(R.drawable.ic_guide, Ui.BRAND,
                Ui.BRAND_TINT, 44, ""), texts, "", Guide.title(item, ui.lang),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.openGuide(item);
                    }
                }, null), ui.below(10));
        }
    }

    void renderChapter() {
        List<Advice.Step> steps = Guide.steps(topic, ui.lang);
        int ink = Ui.BRAND;
        if (found != null) {
            steps = found.steps;
            ink = Ui.inkOf(found);
        }
        LinearLayout box = ui.card();
        host.addSteps(box, steps, ink);
        host.root().addView(box, ui.below(8));
    }
}
