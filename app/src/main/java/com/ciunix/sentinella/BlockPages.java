package com.ciunix.sentinella;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * «Sospendi Internet» e «Blocca dal router»: lo fa la persona, nella pagina del router e con la
 * sua password. Qui trova l'indirizzo da cercare, pronto da copiare, e dove si tocca di solito in
 * quel router. L'app non cambia nulla nel router e non disturba nessun apparecchio.
 */
class BlockPages {

    private final MainActivity host;
    private final Ui ui;
    private final DevicePages devices;
    private String key = "";
    private RouterSteps.Aim aim = RouterSteps.Aim.BLOCK;

    BlockPages(MainActivity host, Ui ui, DevicePages devices) {
        this.host = host;
        this.ui = ui;
        this.devices = devices;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    void setTarget(String newKey, RouterSteps.Aim newAim) {
        key = newKey;
        aim = newAim;
    }

    String title() {
        if (aim == RouterSteps.Aim.PAUSE) {
            return s(R.string.net_pause);
        }
        return s(R.string.dev_block);
    }

    void render() {
        Verdict.Finding finding = devices.findingFor(key);
        if (finding == null || finding.device == null) {
            host.root().addView(ui.label(s(R.string.dev_gone), 17, Ui.TEXT, false),
                ui.below(16));
            return;
        }
        NetworkScanner.Device router = null;
        Census.Net net = Inspector.shownNet(host);
        if (net != null) {
            router = DevicePages.routerOf(Inspector.census(host), net);
        }
        addWho(finding);
        if (finding.isActive() && DevicePages.isCamera(finding)) {
            addEvidence(finding);
        }
        addAddress(finding);
        RouterSteps how = RouterSteps.of(router, aim, ui.lang);
        addSteps(how);
        addRouterPage(net, router, !how.app.isEmpty());
        addAfter(finding);
    }

    /** Chi lo fa, e che cosa cambia davvero: né più né meno. */
    private void addWho(Verdict.Finding finding) {
        LinearLayout box = ui.card();
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.addView(ui.badge(finding, 48));
        LinearLayout texts = ui.column();
        texts.addView(ui.lines(ui.label(finding.name, 19, Ui.TEXT, true), 2));
        String effect = s(R.string.block_effect);
        if (aim == RouterSteps.Aim.PAUSE) {
            effect = s(R.string.pause_effect);
        }
        if (DevicePages.isCamera(finding) || !finding.identified) {
            effect = effect + " " + s(R.string.block_records);
        }
        texts.addView(ui.label(effect, 15, Ui.TEXT, false), ui.below(4));
        line.addView(texts, ui.rest(12));
        box.addView(line);
        host.root().addView(box, ui.below(4));
        LinearLayout who = ui.line();
        who.setGravity(Gravity.TOP);
        who.setBackground(ui.rounded(Ui.WARN_TINT, 18));
        who.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        who.addView(ui.icon(R.drawable.ic_router, Ui.WARN, 24));
        LinearLayout words = ui.column();
        words.addView(ui.label(s(R.string.block_who), 16, Ui.WARN, true));
        words.addView(ui.label(s(R.string.block_who_text), 15, Ui.TEXT, false), ui.below(2));
        who.addView(words, ui.rest(12));
        host.root().addView(who, ui.below(10));
    }

    /** Davanti a una telecamera sospetta prima le prove: staccarla avvisa chi la guarda. */
    private void addEvidence(final Verdict.Finding finding) {
        LinearLayout line = ui.line();
        line.setGravity(Gravity.TOP);
        line.setBackground(ui.rounded(Ui.ALERT_TINT, 18));
        line.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        line.addView(ui.icon(R.drawable.ic_alert, Ui.ALERT, 24));
        line.addView(ui.label(s(R.string.block_evidence), 16, Ui.ALERT, true), ui.rest(12));
        host.root().addView(line, ui.below(10));
        host.root().addView(ui.button(R.drawable.ic_checklist, s(R.string.dev_what_to_do),
            Ui.ALERT_TINT, Ui.ALERT, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.openSteps(finding);
                }
            }), ui.below(10));
    }

    private void addAddress(Verdict.Finding finding) {
        host.addHeading(s(R.string.block_address));
        final String mac = finding.device.mac;
        final String ip = finding.device.ip;
        String wanted = mac;
        String note = "";
        if (mac.isEmpty()) {
            wanted = ip;
            note = s(R.string.block_no_mac);
        } else if (RadioRules.isRandomMac(mac)) {
            note = s(R.string.block_random);
        }
        final String address = wanted;
        LinearLayout box = ui.card();
        TextView big = ui.mono(address, 19, Ui.TEXT);
        big.setTextIsSelectable(true);
        box.addView(big);
        LinearLayout line = ui.line();
        TextView small = ui.mono("", 14, Ui.SOFT);
        if (!mac.isEmpty()) {
            small.setText(ip);
            small.setTextIsSelectable(true);
        }
        line.addView(small, ui.rest(0));
        line.addView(copyButton(address), ui.beside(8));
        box.addView(line, ui.below(6));
        if (!note.isEmpty()) {
            box.addView(ui.label(note, 14, Ui.SOFT, false), ui.below(10));
        }
        host.root().addView(box, ui.below(8));
    }

    private View copyButton(final String address) {
        return ui.chipButton(R.drawable.ic_save, s(R.string.block_copy), Ui.BRAND_TINT, Ui.BRAND,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    copy(address);
                }
            });
    }

    private void copy(String address) {
        ClipboardManager clipboard =
            (ClipboardManager) host.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText(s(R.string.block_address), address));
        // Da Android 13 lo dice il telefono stesso
        if (Build.VERSION.SDK_INT < 33) {
            host.toast(s(R.string.tech_copied));
        }
    }

    /** I passi della marca, o quelli che valgono quasi ovunque: si dice sempre quali sono. */
    private void addSteps(RouterSteps how) {
        String heading = s(R.string.block_steps);
        String note = "";
        if (!how.maker.isEmpty() && how.general) {
            note = s(R.string.block_general, how.maker);
        } else if (!how.maker.isEmpty()) {
            heading = s(R.string.block_steps_maker, how.maker);
            note = s(R.string.block_menus);
        }
        host.addHeading(heading);
        LinearLayout box = ui.card();
        for (int index = 0; index < how.steps.size(); index++) {
            LinearLayout line = ui.line();
            line.setGravity(Gravity.TOP);
            // Allineate sulla prima riga, quelle di due perdono il fondo dell'ultima
            line.setBaselineAligned(false);
            TextView number = ui.label(String.valueOf(index + 1), 15, Ui.BRAND, true);
            number.setGravity(Gravity.CENTER);
            number.setBackground(ui.circle(Ui.BRAND_TINT));
            line.addView(number, new LinearLayout.LayoutParams(ui.dp(28), ui.dp(28)));
            line.addView(ui.label(how.steps.get(index), 16, Ui.TEXT, false), ui.rest(12));
            int gap = 12;
            if (index == 0) {
                gap = 0;
            }
            box.addView(line, ui.below(gap));
        }
        if (!note.isEmpty()) {
            box.addView(ui.label(note, 14, Ui.SOFT, false), ui.below(12));
        }
        host.root().addView(box, ui.below(8));
    }

    /**
     * La pagina del router la apre la persona: la password la scrive lei, qui non si prova. Se i
     * passi sono in un'app la pagina resta, ma in secondo piano.
     */
    private void addRouterPage(Census.Net net, NetworkScanner.Device router, boolean inApp) {
        if (router != null && !router.getAdminUrl().isEmpty()) {
            Verdict.Finding shown = Verdict.describe(router, router.key, null, ui.lang);
            View.OnClickListener opener = devices.adminListener(shown, router.getAdminUrl());
            if (inApp) {
                host.root().addView(ui.secondary(R.drawable.ic_external,
                    s(R.string.dev_open_router), opener), ui.below(14));
            } else {
                host.root().addView(ui.primary(R.drawable.ic_external,
                    s(R.string.dev_open_router), opener), ui.below(14));
            }
            return;
        }
        String address = "";
        if (net != null) {
            address = net.gateway;
        }
        if (!address.isEmpty()) {
            TextView note = ui.label(s(R.string.block_no_page, address), 15, Ui.TEXT, false);
            note.setTextIsSelectable(true);
            host.root().addView(note, ui.below(14));
        }
    }

    /** Come si torna indietro, e che cosa da qui si può ancora vedere. */
    private void addAfter(final Verdict.Finding finding) {
        int note = R.string.block_after;
        if (aim == RouterSteps.Aim.PAUSE) {
            note = R.string.pause_after;
        }
        host.root().addView(ui.label(s(note), 15, Ui.SOFT, false), ui.below(18));
        if (aim == RouterSteps.Aim.BLOCK) {
            host.root().addView(ui.secondary(R.drawable.ic_waves, s(R.string.block_check),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        host.openTech(finding.key, TechPages.Mode.PING);
                    }
                }), ui.below(10));
        }
    }
}
