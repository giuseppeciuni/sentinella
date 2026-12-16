package com.ciunix.sentinella;

import android.content.Intent;

import java.io.File;
import java.util.List;

/**
 * Controllo guidato della stanza: un punto alla volta, con foto, note e alla fine un resoconto
 * in PDF da tenere o da mandare.
 */
class RoomPages {

    private final MainActivity host;
    private final Ui ui;

    RoomPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    /** Ridisegna la pagina; può succedere in ogni momento, anche mentre l'utente scrive. */
    void render() {
        host.addTitle(host.getString(R.string.room_title), "");
    }

    /** Il tasto Indietro: vero se è bastato tornare a una parte precedente di questa pagina. */
    boolean onBack() {
        return false;
    }

    /** Cartella in cui la ricerca ottica mette le foto scattate. */
    File photoFolder() {
        return new File(host.getFilesDir(), "stanze/sciolte");
    }

    /** Foto appena scattate nella ricerca ottica: nomi dei file dentro photoFolder(). */
    void addPhotos(List<String> names) {
    }

    /** Risposta a una schermata aperta da qui con host.startActivityForResult. */
    void onResult(int requestCode, int resultCode, Intent data) {
    }
}
