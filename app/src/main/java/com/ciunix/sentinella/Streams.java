package com.ciunix.sentinella;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Ricorda, solo per le telecamere che l'utente ha dichiarato proprie, come raggiungerne il
 * flusso: indirizzo RTSP e, se servono, nome utente e password che l'utente già conosce.
 * I dati restano nelle preferenze private dell'app (escluse dal backup), la password è cifrata
 * (vedi Vault) e tutto si cancella con «Dimentica questa telecamera» o «Non lo conosco più».
 * Qui non si prova e non si indovina nulla: si salva e si rilegge esattamente ciò che l'utente ha
 * scritto. Una voce per ogni dispositivo del censimento, con la stessa chiave (es. "mac:...").
 */
class Streams {

    /** Prefisso della chiave nelle preferenze: tiene i flussi separati dal resto. */
    private static final String PREFIX = "stream:";
    /** Versione del formato salvato: così domani lo posso cambiare senza confondere il vecchio. */
    private static final String VERSION = "2";
    /** Separatore fra i campi. Il Base64 non lo contiene mai: URL e password restano interi. */
    private static final String SEPARATOR = "|";
    private static final int FIELDS = 5;

    /** La configurazione del flusso di una telecamera dichiarata propria. */
    static class Config {
        /** Indirizzo senza credenziali. */
        final String url;
        /** Null se la password salvata non si legge più: va riscritta. */
        final Login login;
        /** Indirizzo IP che la telecamera aveva al momento del salvataggio. */
        final String ip;

        Config(String url, Login login, String ip) {
            this.url = url;
            this.login = login;
            this.ip = ip;
        }

        /**
         * La stessa configurazione per la telecamera che adesso sta a un altro indirizzo: il
         * router può averglielo cambiato, e al vecchio può esserci un apparecchio altrui, a cui
         * le credenziali non devono arrivare. Se l'utente ha scritto l'indirizzo di un altro
         * apparecchio, per esempio di un videoregistratore, resta com'è.
         */
        Config movedTo(String now) {
            Rtsp.Address address = Rtsp.Address.parse(url);
            boolean moved = address != null && !now.isEmpty() && !now.equals(ip)
                && address.host.equals(ip);
            if (!moved) {
                return this;
            }
            return new Config(address.withHost(now).text(), login, now);
        }
    }

    private Streams() {
    }

    private static String keyOf(String deviceKey) {
        return PREFIX + deviceKey;
    }

    /** La configurazione salvata, oppure null se non c'è o è rovinata. */
    static Config get(Context context, String deviceKey) {
        String stored = Inspector.preferences(context).getString(keyOf(deviceKey), null);
        if (stored == null) {
            return null;
        }
        // -1: tiene anche i campi vuoti
        String[] parts = stored.split("\\|", -1);
        if (parts.length != FIELDS || !parts[0].equals(VERSION)) {
            return null;
        }
        String url = decode(parts[1]);
        String user = decode(parts[2]);
        String ip = decode(parts[4]);
        if (url == null || user == null || ip == null) {
            return null;
        }
        String password = Vault.open(parts[3]);
        if (password == null) {
            return new Config(url, null, ip);
        }
        return new Config(url, new Login(user, password), ip);
    }

    /** Salva la configurazione di una telecamera propria, sovrascrivendo quella di prima. */
    static void save(Context context, String deviceKey, Config config) {
        String text = VERSION + SEPARATOR + encode(config.url) + SEPARATOR
            + encode(config.login.user) + SEPARATOR + Vault.close(config.login.password)
            + SEPARATOR + encode(config.ip);
        Inspector.preferences(context).edit().putString(keyOf(deviceKey), text).apply();
    }

    /** Dimentica questa telecamera: cancella dal telefono indirizzo e credenziali. */
    static void forget(Context context, String deviceKey) {
        Inspector.preferences(context).edit().remove(keyOf(deviceKey)).apply();
    }

    /** Il censimento ha trovato una chiave più solida per lo stesso apparecchio. */
    static void rename(Context context, String oldKey, String newKey) {
        SharedPreferences preferences = Inspector.preferences(context);
        String stored = preferences.getString(keyOf(oldKey), null);
        if (stored != null) {
            preferences.edit().putString(keyOf(newKey), stored).remove(keyOf(oldKey)).apply();
        }
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    /** Decodifica un campo; null se il testo salvato non è un Base64 valido. */
    private static String decode(String value) {
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException error) {
            return null;
        }
    }
}
