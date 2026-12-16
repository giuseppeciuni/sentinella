package com.ciunix.sentinella;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Produttore della scheda di rete, ricavato dalle prime cifre dell'indirizzo MAC.
 * L'elenco è un file di testo dentro l'app (vedi tools/VendorList.java): nessuna richiesta
 * esce dal telefono. Nessuna classe Android: tutto si collauda su un PC.
 */
public class Vendors {

    /** Produttore, con il tipo di apparecchio che di solito fabbrica. */
    public static class Maker {
        public final String name;
        /** Che cosa produce quasi sempre, oppure null se fa un po' di tutto. */
        public final Symbol symbol;

        Maker(String name, Symbol symbol) {
            this.name = name;
            this.symbol = symbol;
        }
    }

    // Lunghezze dei prefissi assegnati dall'IEEE, in cifre esadecimali: vince il più lungo
    private static final int[] PREFIX_LENGTHS = {6, 7, 9};

    /**
     * Cerca i produttori di più indirizzi con una sola lettura dell'elenco, che così non
     * resta in memoria. Riga: codice del tipo, nome, tabulazione, prefissi.
     */
    public static Map<String, Maker> find(Collection<String> macs, Reader source)
            throws IOException {
        Map<String, List<String>> wanted = new HashMap<String, List<String>>();
        for (String mac : macs) {
            // Un indirizzo casuale non appartiene a nessun produttore
            if (RadioRules.isMac(mac) && !RadioRules.isRandomMac(mac)) {
                String digits = mac.replace(":", "").toUpperCase(Locale.ROOT);
                for (int length : PREFIX_LENGTHS) {
                    String prefix = digits.substring(0, length);
                    if (!wanted.containsKey(prefix)) {
                        wanted.put(prefix, new ArrayList<String>());
                    }
                    wanted.get(prefix).add(mac);
                }
            }
        }
        Map<String, Maker> found = new HashMap<String, Maker>();
        if (wanted.isEmpty()) {
            return found;
        }
        Map<String, Integer> matched = new HashMap<String, Integer>();
        BufferedReader reader = new BufferedReader(source, 65536);
        String line = reader.readLine();
        while (line != null) {
            readLine(line, wanted, matched, found);
            line = reader.readLine();
        }
        return found;
    }

    private static void readLine(String line, Map<String, List<String>> wanted,
                                 Map<String, Integer> matched, Map<String, Maker> found) {
        int tab = line.indexOf('\t');
        if (tab < 2) {
            return;
        }
        int start = tab + 1;
        while (start < line.length()) {
            int end = line.indexOf(' ', start);
            if (end < 0) {
                end = line.length();
            }
            String prefix = line.substring(start, end);
            List<String> macs = wanted.get(prefix);
            if (macs != null) {
                for (String mac : macs) {
                    Integer previous = matched.get(mac);
                    if (previous == null || previous < prefix.length()) {
                        matched.put(mac, prefix.length());
                        found.put(mac, new Maker(line.substring(1, tab),
                            symbolFor(line.charAt(0))));
                    }
                }
            }
            start = end + 1;
        }
    }

    /** Traduce il codice del tipo scritto nell'elenco. */
    static Symbol symbolFor(char code) {
        switch (code) {
            case 'c':
                return Symbol.CAMERA;
            case 's':
                return Symbol.SMART;
            case 'w':
                return Symbol.VACUUM;
            case 'h':
                return Symbol.SPEAKER;
            case 'v':
                return Symbol.TV;
            case 't':
                return Symbol.PHONE;
            case 'k':
                return Symbol.COMPUTER;
            case 'p':
                return Symbol.PRINTER;
            case 'g':
                return Symbol.CONSOLE;
            case 'n':
                return Symbol.STORAGE;
            case 'r':
                return Symbol.ROUTER;
            default:
                return null;
        }
    }
}
