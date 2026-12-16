package com.ciunix.sentinella;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import java.io.File;

/**
 * Cerca un obiettivo con la torcia e la fotocamera, e guarda da vicino ciò che riflette.
 * Trova anche telecamere spente o senza rete, che il controllo della rete non può vedere.
 */
public class LensActivity extends Activity {

    /** Nel risultato: nomi (non percorsi) delle foto scattate, dentro la cartella ricevuta. */
    static final String RESULT_PHOTOS = "photos";
    private static final String EXTRA_FOLDER = "folder";
    private static final String EXTRA_CLOSE_UP = "close_up";

    private Ui ui;

    /**
     * folder: dove mettere le foto che l'utente scatta; può non esistere ancora.
     * closeUp: comincia dalla lente d'ingrandimento invece che dalla ricerca.
     */
    static Intent intent(Context context, File folder, boolean closeUp) {
        Intent intent = new Intent(context, LensActivity.class);
        intent.putExtra(EXTRA_FOLDER, folder.getPath());
        intent.putExtra(EXTRA_CLOSE_UP, closeUp);
        return intent;
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Locales.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ui = new Ui(this);
        setContentView(ui.label(getString(R.string.lens_title), 22, Ui.TEXT, true));
    }
}
