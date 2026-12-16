package com.ciunix.sentinella;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.Toast;

/**
 * Suoni brevi dell'app, per chi guarda la stanza e non lo schermo. Si spengono tutti insieme, da
 * Impostazioni o dal pulsante nelle pagine che li usano. Con il telefono in silenzioso o in
 * vibrazione tacciono comunque: chi l'ha zittito non deve farsi sentire per colpa dell'app.
 *
 * Un solo AudioTrack statico, creato al primo suono: a ogni suono si ferma, si riscrive il breve
 * campione (la scrittura statica riparte sempre dall'inizio del buffer) e si riavvia. Nessun
 * thread, nessuna attesa, nessuna allocazione dopo la prima volta. Nessuna richiesta di focus:
 * la musica o la chiamata di chi usa il telefono non si fermano per un beep.
 */
class Beeper {

    private static final String TAG = "Sentinella";
    private static final String KEY_SOUNDS = "sounds";
    private static final int RATE = 44100;
    /** Spazio per il suono più lungo, le due note: il resto del buffer resta muto. */
    private static final int BUFFER_MS = 260;
    private static final int TICK_MS = 70;
    private static final int NOTE_MS = 115;
    private static final int GAP_MS = 20;
    private static final int FADE_MS = 8;
    private static final double LOW_HZ = 600.0;
    private static final double HIGH_HZ = 1500.0;
    /** Volume moderato: un terzo del massimo del campione. */
    private static final double LOUDNESS = 0.33;

    private final Context context;
    private final short[] samples = new short[RATE * BUFFER_MS / 1000];
    private AudioTrack track = null;
    /** Vero se il telefono ha rifiutato la traccia: da lì in poi questo oggetto tace. */
    private boolean refused = false;
    private boolean released = false;
    /** Suoni passati al telefono, dopo tutti i controlli: lo leggono le prove. */
    int played = 0;

    Beeper(Context context) {
        this.context = context.getApplicationContext();
    }

    /** Vero se l'utente vuole i suoni: di norma sì. */
    static boolean isOn(Context context) {
        return Inspector.preferences(context).getBoolean(KEY_SOUNDS, true);
    }

    static void setOn(Context context, boolean on) {
        Inspector.preferences(context).edit().putBoolean(KEY_SOUNDS, on).apply();
    }

    /** Vero se il telefono è in silenzioso o in vibrazione. */
    static boolean isPhoneSilent(Context context) {
        AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        return manager == null || manager.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
    }

    /**
     * Un beep breve. strength da 0 (debole, grave) a 1 (forte, acuto). Non fa aspettare nessuno.
     */
    void tick(double strength) {
        if (!mayPlay()) {
            return;
        }
        // Anche un valore non numerico diventa il beep più debole
        double level = 0.0;
        if (strength > 0.0) {
            level = Math.min(1.0, strength);
        }
        clear();
        tone(0, TICK_MS, LOW_HZ + (HIGH_HZ - LOW_HZ) * level);
        play();
    }

    /** Due note: ho trovato qualcosa da guardare. */
    void found() {
        if (!mayPlay()) {
            return;
        }
        clear();
        int second = RATE * (NOTE_MS + GAP_MS) / 1000;
        tone(0, NOTE_MS, 880.0);
        tone(second, NOTE_MS, 1320.0);
        play();
    }

    /** Libera l'audio: da qui in poi questo oggetto tace. */
    void release() {
        released = true;
        drop();
    }

    // ---------------------------------------------------------------- suono

    /** Silenzio se lo chiede l'utente, il telefono, o una chiamata in corso. */
    private boolean mayPlay() {
        if (released || refused || !isOn(context)) {
            return false;
        }
        AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (manager == null) {
            return false;
        }
        // Squillo, chiamata o videochiamata: un beep si sentirebbe nella conversazione
        return manager.getRingerMode() == AudioManager.RINGER_MODE_NORMAL
            && manager.getMode() == AudioManager.MODE_NORMAL;
    }

    private void clear() {
        for (int index = 0; index < samples.length; index++) {
            samples[index] = 0;
        }
    }

    /** Sinusoide con attacco e coda morbidi, perché il suono non scatti. */
    private void tone(int start, int millis, double hertz) {
        int count = Math.min(RATE * millis / 1000, samples.length - start);
        int fade = RATE * FADE_MS / 1000;
        double step = 2.0 * Math.PI * hertz / RATE;
        for (int index = 0; index < count; index++) {
            double envelope = 1.0;
            if (index < fade) {
                envelope = (double) index / fade;
            } else if (count - index < fade) {
                envelope = (double) (count - index) / fade;
            }
            double value = Math.sin(step * index) * envelope * LOUDNESS;
            samples[start + index] = (short) (value * Short.MAX_VALUE);
        }
    }

    private void play() {
        played = played + 1;
        try {
            if (track == null) {
                track = build();
            }
            if (track.getPlayState() != AudioTrack.PLAYSTATE_STOPPED) {
                track.stop();
            }
            track.write(samples, 0, samples.length);
            if (track.getState() != AudioTrack.STATE_INITIALIZED
                    || track.reloadStaticData() != AudioTrack.SUCCESS) {
                // Il telefono non accetta il campione: riprovare a ogni beep costerebbe troppo
                drop();
                refused = true;
                return;
            }
            track.play();
        } catch (RuntimeException error) {
            // Traccia rifiutata o servizio audio riavviato: per questa volta niente suono, e la
            // prossima si riprova da capo, finché la creazione stessa non fallisce
            Log.w(TAG, "Suono non riprodotto: " + error);
            drop();
            if (error instanceof UnsupportedOperationException) {
                refused = true;
            }
        }
    }

    private AudioTrack build() {
        AudioTrack created = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder()
                // Volume di musica e video: quello dei suoni di sistema su molti telefoni è quasi
                // muto, e con i tasti laterali non si regola
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            .setAudioFormat(new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build())
            .setBufferSizeInBytes(samples.length * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build();
        if (created.getState() == AudioTrack.STATE_UNINITIALIZED) {
            created.release();
            throw new UnsupportedOperationException("Traccia non inizializzata");
        }
        return created;
    }

    private void drop() {
        if (track != null) {
            try {
                track.release();
            } catch (RuntimeException error) {
                Log.w(TAG, "Rilascio dell'audio: " + error);
            }
            track = null;
        }
    }

    // ---------------------------------------------------------------- pulsante

    /** Pulsante con l'altoparlante, che accende e spegne i suoni e mostra come sono adesso. */
    static View toggle(final Context context, Ui ui, int ink) {
        final FrameLayout button = ui.iconButton(R.drawable.ic_volume, "", ink, null);
        show(context, button);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean on = !isOn(context);
                setOn(context, on);
                show(context, button);
                if (on && isPhoneSilent(context)) {
                    Toast.makeText(context, context.getString(R.string.sounds_phone_silent),
                        Toast.LENGTH_SHORT).show();
                }
            }
        });
        return button;
    }

    /** L'icona dice come sono i suoni, il nome che cosa fa un tocco. */
    private static void show(Context context, FrameLayout button) {
        ImageView icon = (ImageView) button.getChildAt(0);
        if (isOn(context)) {
            icon.setImageResource(R.drawable.ic_volume);
            button.setContentDescription(context.getString(R.string.sounds_turn_off));
        } else {
            icon.setImageResource(R.drawable.ic_volume_off);
            button.setContentDescription(context.getString(R.string.sounds_turn_on));
        }
    }
}
