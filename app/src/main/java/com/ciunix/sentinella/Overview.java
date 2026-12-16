package com.ciunix.sentinella;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Che cosa c'è da guardare, sezione per sezione. I dispositivi vengono dal censimento, quindi
 * si vedono anche prima di un nuovo controllo; reti, rischi e tracker dall'ultimo controllo.
 */
class Overview {

    private final List<Verdict.Finding> watch = new ArrayList<Verdict.Finding>();

    static Overview of(Context context, Lang lang) {
        Overview overview = new Overview();
        Census.Net net = Inspector.shownNet(context);
        if (net != null) {
            Census census = Inspector.census(context);
            for (Census.Entry entry : census.entries(net)) {
                if (census.stateOf(net, entry) != Census.State.OFFLINE) {
                    overview.add(Verdict.describe(entry.device, entry.key,
                        census.knownFor(entry.key), lang));
                }
            }
        }
        Inspector.Outcome outcome = Inspector.getLastOutcome();
        if (outcome != null) {
            for (Verdict.Finding finding : outcome.verdict.findings) {
                if (finding.source != Verdict.Source.DEVICE) {
                    overview.add(finding);
                }
            }
        }
        Collections.sort(overview.watch, new Comparator<Verdict.Finding>() {
            @Override
            public int compare(Verdict.Finding first, Verdict.Finding second) {
                return Boolean.compare(second.level == Verdict.Level.ALERT,
                    first.level == Verdict.Level.ALERT);
            }
        });
        return overview;
    }

    private void add(Verdict.Finding finding) {
        if (finding.isActive()) {
            watch.add(finding);
        }
    }

    /** Le cose da guardare in una sezione, le più gravi per prime. */
    List<Verdict.Finding> watch(Section section) {
        List<Verdict.Finding> found = new ArrayList<Verdict.Finding>();
        for (Verdict.Finding finding : watch) {
            if (Section.of(finding) == section) {
                found.add(finding);
            }
        }
        return found;
    }

    /** Colore del numero di una sezione: rosso se c'è almeno un sospetto, ambra altrimenti. */
    int ink(Section section) {
        for (Verdict.Finding finding : watch(section)) {
            if (finding.level == Verdict.Level.ALERT) {
                return Ui.ALERT;
            }
        }
        return Ui.WARN;
    }
}
