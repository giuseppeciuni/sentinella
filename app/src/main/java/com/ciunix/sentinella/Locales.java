package com.ciunix.sentinella;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.util.Locale;

/**
 * Sceglie la lingua dell'app. "" significa seguire quella del telefono; altrimenti "it" o "en".
 * Ogni Activity e il servizio avvolgono il loro contesto in attachBaseContext, così i testi di
 * res/values prendono la lingua giusta. Il motore riceve invece un Lang.
 */
class Locales {

    static final String KEY = "lingua";
    /** Lingue offerte nel selettore: codice e come si chiamano nella loro lingua. */
    static final String[][] CHOICES = {
        {"", ""}, {"it", "Italiano"}, {"en", "English"}
    };

    static String saved(Context context) {
        return Inspector.preferences(context).getString(KEY, "");
    }

    /** Salva la lingua scelta. Chi chiama poi ricrea la schermata. */
    static void setLanguage(Context context, String tag) {
        Inspector.preferences(context).edit().putString(KEY, tag).apply();
    }

    /** Avvolge il contesto con la lingua scelta. Va chiamato in attachBaseContext. */
    static Context wrap(Context base) {
        String tag = saved(base);
        if (tag.isEmpty()) {
            // «Sistema»: rimetto a posto il valore predefinito, che una scelta precedente può
            // aver forzato, e lascio al telefono la sua lingua
            Locale.setDefault(systemLocale());
            return base;
        }
        Locale locale = Locale.forLanguageTag(tag);
        Locale.setDefault(locale);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }

    /** Lingua effettiva adesso, per il motore. */
    static Lang lang(Context context) {
        String tag = saved(context);
        if (tag.isEmpty()) {
            // La lingua vera del telefono, non quella che una scelta precedente ha forzato
            tag = systemLocale().getLanguage();
        }
        return Lang.of(tag);
    }

    /** Lingua impostata nel telefono, indipendente da ciò che l'app ha forzato. */
    private static Locale systemLocale() {
        return Resources.getSystem().getConfiguration().getLocales().get(0);
    }
}
