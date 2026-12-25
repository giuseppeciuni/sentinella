package com.ciunix.sentinella;

import android.content.Intent;
import android.nfc.NdefMessage;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * «Leggi con l'NFC»: un tracker trovato o un'etichetta sospetta, appoggiati al telefono. Mentre
 * la pagina è aperta il telefono è in modalità lettura: Android non apre da solo gli indirizzi
 * delle etichette, e l'app li mostra senza aprirli. Mai si scrive su un'etichetta. Chiesto dal
 * proprietario (dicembre 2026), con il permesso NFC.
 */
final class NfcPages {

    private final MainActivity host;
    private final Ui ui;
    private NfcTag tag = null;
    private String tagId = "";
    private boolean reading = false;
    private long readAt = 0;
    /** Vero quando questa lettura è già stata aggiunta al controllo della stanza. */
    private boolean added = false;

    NfcPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    void reset() {
        tag = null;
        tagId = "";
        added = false;
    }

    /** null se il telefono non ha l'NFC. */
    private NfcAdapter adapter() {
        try {
            return NfcAdapter.getDefaultAdapter(host);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Lo stato per la scheda del Controllo: null se il telefono non ha l'NFC. */
    static Boolean isOn(MainActivity host) {
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(host);
            if (adapter == null) {
                return null;
            }
            return Boolean.valueOf(adapter.isEnabled());
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- pagina

    void render() {
        NfcAdapter adapter = adapter();
        if (adapter == null) {
            host.root().addView(ui.label(s(R.string.nfc_missing), 16, Ui.SOFT, false),
                ui.below(12));
            return;
        }
        boolean on = false;
        try {
            on = adapter.isEnabled();
        } catch (RuntimeException e) {
            on = false;
        }
        String state = s(R.string.nfc_state_off);
        if (on) {
            state = s(R.string.nfc_state_on);
        }
        host.root().addView(ui.label(state, 16, Ui.TEXT, true), ui.below(12));
        if (on) {
            host.root().addView(ui.label(s(R.string.nfc_off_hint), 14, Ui.SOFT, false),
                ui.below(4));
        }
        host.root().addView(ui.secondary(R.drawable.ic_gear, s(R.string.nfc_settings),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    openSettings();
                }
            }), ui.below(10));
        host.addHeading(s(R.string.nfc_read));
        if (!on) {
            host.root().addView(ui.label(s(R.string.nfc_read_off), 15, Ui.SOFT, false),
                ui.below(4));
            return;
        }
        host.root().addView(ui.label(s(R.string.nfc_read_how), 15, Ui.TEXT, false),
            ui.below(4));
        host.root().addView(ui.label(s(R.string.nfc_read_safe), 14, Ui.SOFT, false),
            ui.below(6));
        if (tag != null) {
            addTag();
        }
    }

    private void addTag() {
        host.addHeading(s(R.string.nfc_found));
        if (tag.hasApple()) {
            host.root().addView(ui.label(s(R.string.nfc_apple), 15, Ui.ALERT, true),
                ui.below(4));
            host.root().addView(ui.label(s(R.string.nfc_apple_text), 14, Ui.SOFT, false),
                ui.below(2));
        }
        if (tag.items.isEmpty()) {
            host.root().addView(ui.label(s(R.string.nfc_empty), 15, Ui.SOFT, false),
                ui.below(6));
        }
        for (NfcTag.Item item : tag.items) {
            LinearLayout card = ui.column();
            card.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10));
            card.setBackground(ui.rounded(Ui.CARD, 16));
            card.addView(ui.label(NfcTag.kindName(item.kind, ui.lang), 14, Ui.SOFT, true));
            String value = item.value;
            if (value.isEmpty()) {
                value = s(R.string.nfc_blank);
            }
            card.addView(ui.label(value, 15, Ui.TEXT, false), ui.below(2));
            for (String part : item.parts) {
                card.addView(ui.label(part, 13, Ui.SOFT, false), ui.below(1));
            }
            String warning = NfcTag.warning(item.kind, ui.lang);
            if (!warning.isEmpty()) {
                card.addView(ui.label(warning, 13, Ui.WARN, false), ui.below(4));
            }
            host.root().addView(card, ui.below(8));
        }
        if (tag.broken) {
            host.root().addView(ui.label(s(R.string.nfc_broken), 13, Ui.SOFT, false),
                ui.below(6));
        }
        if (!tagId.isEmpty()) {
            host.root().addView(ui.label(s(R.string.nfc_id, tagId), 13, Ui.SOFT, false),
                ui.below(6));
        }
        addToRoom();
    }

    /** Con un controllo della stanza aperto: la lettura va nel suo punto, e quindi nel PDF. */
    private void addToRoom() {
        final RoomCheck.Stop stop = host.roomPages().readingStop();
        if (stop == null) {
            return;
        }
        if (added) {
            host.root().addView(ui.label(s(R.string.nfc_added_room, stop.title(ui.lang)), 14,
                Ui.SOFT, false), ui.below(10));
            return;
        }
        host.root().addView(ui.primary(R.drawable.ic_checklist, s(R.string.nfc_add_room),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    if (host.roomPages().addReading(readAt, tagId, tag)) {
                        added = true;
                        host.toast(s(R.string.nfc_added_room, stop.title(ui.lang)));
                    } else {
                        host.toast(s(R.string.nfc_add_full));
                    }
                    host.render();
                }
            }), ui.below(12));
    }

    private void openSettings() {
        try {
            host.startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));
        } catch (RuntimeException e) {
            Toast.makeText(host, s(R.string.nfc_no_settings), Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- lettura

    /** Solo con la pagina in primo piano: Android lo vuole, e fuori di qui non serve. */
    void start() {
        if (reading) {
            return;
        }
        NfcAdapter adapter = adapter();
        if (adapter == null) {
            return;
        }
        int flags = NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
            | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V;
        try {
            adapter.enableReaderMode(host, new NfcAdapter.ReaderCallback() {
                @Override
                public void onTagDiscovered(Tag found) {
                    heard(found);
                }
            }, flags, null);
            reading = true;
        } catch (RuntimeException e) {
            // NFC spento o tolto nel frattempo: la pagina lo dice al prossimo giro
            reading = false;
        }
    }

    void stop() {
        if (!reading) {
            return;
        }
        reading = false;
        NfcAdapter adapter = adapter();
        if (adapter == null) {
            return;
        }
        try {
            adapter.disableReaderMode(host);
        } catch (RuntimeException e) {
            // La schermata se ne va comunque: Android chiude la lettura da solo
        }
    }

    /**
     * Arriva su un filo di Android. Si usa il messaggio che Android ha già letto per scoprire
     * l'etichetta: nessuna altra domanda all'etichetta, nessuna scrittura.
     */
    private void heard(Tag found) {
        byte[] raw = null;
        String id = "";
        try {
            Ndef ndef = Ndef.get(found);
            if (ndef != null) {
                NdefMessage message = ndef.getCachedNdefMessage();
                if (message != null) {
                    raw = message.toByteArray();
                }
            }
            byte[] uid = found.getId();
            if (uid != null && uid.length <= 16) {
                id = Facts.hex(uid, 0, uid.length, 16);
            }
        } catch (RuntimeException e) {
            raw = null;
        }
        final NfcTag read = NfcTag.read(raw);
        final String readId = id;
        host.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                tag = read;
                tagId = readId;
                readAt = System.currentTimeMillis();
                added = false;
                if (MainActivity.PAGE_NFC.equals(host.currentPage())) {
                    host.render();
                }
            }
        });
    }
}
