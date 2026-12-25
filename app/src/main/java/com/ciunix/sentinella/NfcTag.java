package com.ciunix.sentinella;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Che cosa c'è scritto in un'etichetta NFC (formato NDEF del NFC Forum): indirizzi, testi, reti
 * Wi-Fi, app da aprire, contatti. Si legge e si mostra, mai si apre né si esegue: l'etichetta può
 * essere di chi vuole far fare qualcosa al telefono. Un AirTag trovato, appoggiato al telefono, dà
 * un indirizzo di Apple con il suo numero di serie: lo si mostra così com'è, con i suoi parametri,
 * perché il formato esatto Apple non lo pubblica.
 *
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public final class NfcTag {

    /** Un'etichetta vera sta in pochi kB: oltre è un inganno. */
    static final int MAX_BYTES = 32 * 1024;
    static final int MAX_RECORDS = 20;
    static final int MAX_DEPTH = 2;
    static final int MAX_TEXT = 500;
    static final int MAX_PARTS = 12;

    /** Che cosa è un pezzo dell'etichetta. */
    public enum Kind {
        LINK, TEXT, WIFI, APP, CONTACT, MEDIA, OTHER
    }

    /** Un pezzo dell'etichetta, già pulito. */
    public static final class Item {
        public final Kind kind;
        public final String value;
        /** I parametri di un indirizzo, «nome = valore», nell'ordine in cui ci sono. */
        public final List<String> parts;

        Item(Kind kind, String value, List<String> parts) {
            this.kind = kind;
            this.value = value;
            this.parts = parts;
        }

        /** Vero per un indirizzo di Apple: forse un AirTag o un accessorio di «Dov'è». */
        public boolean isApple() {
            if (kind != Kind.LINK) {
                return false;
            }
            String host = hostOf(value);
            return host.equals("apple.com") || host.endsWith(".apple.com");
        }
    }

    public final List<Item> items = new ArrayList<Item>();
    /** Vero se il contenuto finisce prima del previsto o va oltre i limiti. */
    public boolean broken = false;

    private NfcTag() {
    }

    /** Legge un messaggio NDEF; null o vuoto danno un'etichetta senza pezzi. */
    public static NfcTag read(byte[] raw) {
        NfcTag tag = new NfcTag();
        if (raw == null || raw.length == 0) {
            return tag;
        }
        if (raw.length > MAX_BYTES) {
            tag.broken = true;
            return tag;
        }
        tag.parse(raw, 0, raw.length, 0);
        return tag;
    }

    public boolean hasApple() {
        for (Item item : items) {
            if (item.isApple()) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- lettura

    private void parse(byte[] data, int from, int to, int depth) {
        int at = from;
        while (at < to) {
            if (items.size() >= MAX_RECORDS) {
                broken = true;
                return;
            }
            int header = data[at] & 0xFF;
            boolean shortRecord = (header & 0x10) != 0;
            boolean hasId = (header & 0x08) != 0;
            int tnf = header & 0x07;
            at = at + 1;
            if (at >= to) {
                broken = true;
                return;
            }
            int typeLength = data[at] & 0xFF;
            at = at + 1;
            long payloadLength;
            if (shortRecord) {
                if (at >= to) {
                    broken = true;
                    return;
                }
                payloadLength = data[at] & 0xFF;
                at = at + 1;
            } else {
                if (at + 4 > to) {
                    broken = true;
                    return;
                }
                payloadLength = ((long) (data[at] & 0xFF) << 24) | ((data[at + 1] & 0xFF) << 16)
                    | ((data[at + 2] & 0xFF) << 8) | (data[at + 3] & 0xFF);
                at = at + 4;
            }
            int idLength = 0;
            if (hasId) {
                if (at >= to) {
                    broken = true;
                    return;
                }
                idLength = data[at] & 0xFF;
                at = at + 1;
            }
            long end = (long) at + typeLength + idLength + payloadLength;
            if (end > to) {
                broken = true;
                return;
            }
            String type = new String(data, at, typeLength, StandardCharsets.US_ASCII);
            int payload = at + typeLength + idLength;
            record(tnf, type, data, payload, (int) end, depth);
            at = (int) end;
            if ((header & 0x40) != 0) {
                return;
            }
        }
    }

    private void record(int tnf, String type, byte[] data, int from, int to, int depth) {
        if (tnf == 0) {
            return;
        }
        if (tnf == 1 && type.equals("U")) {
            add(Kind.LINK, uri(data, from, to));
        } else if (tnf == 1 && type.equals("T")) {
            add(Kind.TEXT, text(data, from, to));
        } else if (tnf == 1 && type.equals("Sp")) {
            // Un «poster»: dentro c'è un altro messaggio, di solito indirizzo e titolo
            if (depth + 1 > MAX_DEPTH) {
                broken = true;
                return;
            }
            parse(data, from, to, depth + 1);
        } else if (tnf == 3) {
            add(Kind.LINK, plain(data, from, to));
        } else if (tnf == 4 && type.equalsIgnoreCase("android.com:pkg")) {
            add(Kind.APP, plain(data, from, to));
        } else if (tnf == 2) {
            String mime = type.toLowerCase(Locale.ROOT);
            if (mime.equals("application/vnd.wfa.wsc")) {
                add(Kind.WIFI, wifiName(data, from, to));
            } else if (mime.equals("text/vcard") || mime.equals("text/x-vcard")) {
                add(Kind.CONTACT, plain(data, from, to));
            } else if (mime.startsWith("text/")) {
                add(Kind.TEXT, plain(data, from, to));
            } else {
                add(Kind.MEDIA, tidy(type) + " · " + (to - from) + " byte");
            }
        } else {
            add(Kind.OTHER, tidy(type) + " · " + (to - from) + " byte");
        }
    }

    private void add(Kind kind, String value) {
        List<String> parts = new ArrayList<String>();
        if (kind == Kind.LINK) {
            int ask = value.indexOf('?');
            if (ask >= 0) {
                String[] pairs = value.substring(ask + 1).split("&");
                for (String pair : pairs) {
                    if (pair.isEmpty()) {
                        continue;
                    }
                    if (parts.size() >= MAX_PARTS) {
                        break;
                    }
                    int equal = pair.indexOf('=');
                    if (equal < 0) {
                        parts.add(pair);
                    } else {
                        parts.add(pair.substring(0, equal) + " = " + pair.substring(equal + 1));
                    }
                }
            }
        }
        items.add(new Item(kind, value, parts));
    }

    /** I prefissi abbreviati del record «U», dal documento NFC Forum URI RTD. */
    private static final String[] PREFIXES = {
        "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:",
        "ftp://anonymous:anonymous@", "ftp://ftp.", "ftps://", "sftp://", "smb://", "nfs://",
        "ftp://", "dav://", "news:", "telnet://", "imap:", "rtsp://", "urn:", "pop:", "sip:",
        "sips:", "tftp:", "btspp://", "btl2cap://", "btgoep://", "tcpobex://", "irdaobex://",
        "file://", "urn:epc:id:", "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:",
        "urn:nfc:"
    };

    private static String uri(byte[] data, int from, int to) {
        if (from >= to) {
            return "";
        }
        int code = data[from] & 0xFF;
        String prefix = "";
        if (code < PREFIXES.length) {
            prefix = PREFIXES[code];
        }
        return tidy(prefix + new String(data, from + 1, to - from - 1, StandardCharsets.UTF_8));
    }

    private static String text(byte[] data, int from, int to) {
        if (from >= to) {
            return "";
        }
        int status = data[from] & 0xFF;
        int language = status & 0x3F;
        int start = from + 1 + language;
        if (start > to) {
            return "";
        }
        if ((status & 0x80) != 0) {
            return tidy(new String(data, start, to - start, StandardCharsets.UTF_16));
        }
        return tidy(new String(data, start, to - start, StandardCharsets.UTF_8));
    }

    private static String plain(byte[] data, int from, int to) {
        return tidy(new String(data, from, to - from, StandardCharsets.UTF_8));
    }

    /**
     * Solo il nome della rete (attributo 0x1045, anche dentro la credenziale 0x100E): la chiave
     * non si mostra, chi guarda lo schermo non deve leggerla.
     */
    static String wifiName(byte[] data, int from, int to) {
        int at = from;
        int steps = 0;
        while (at + 4 <= to && steps < 64) {
            steps = steps + 1;
            int type = ((data[at] & 0xFF) << 8) | (data[at + 1] & 0xFF);
            int length = ((data[at + 2] & 0xFF) << 8) | (data[at + 3] & 0xFF);
            int start = at + 4;
            if (start + length > to) {
                return "";
            }
            if (type == 0x1045) {
                return tidy(new String(data, start, length, StandardCharsets.UTF_8));
            }
            if (type == 0x100E) {
                // Si entra nella credenziale: il ciclo continua dal suo primo attributo
                at = start;
            } else {
                at = start + length;
            }
        }
        return "";
    }

    /** Toglie i caratteri di controllo e taglia: il testo arriva da un oggetto sconosciuto. */
    static String tidy(String text) {
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < text.length() && clean.length() < MAX_TEXT; i++) {
            char c = text.charAt(i);
            if (Character.isISOControl(c) || c == '\u202E' || c == '\u202D') {
                clean.append(' ');
            } else {
                clean.append(c);
            }
        }
        return clean.toString().trim();
    }

    static String hostOf(String link) {
        String rest = link.toLowerCase(Locale.ROOT);
        int scheme = rest.indexOf("://");
        if (scheme < 0) {
            return "";
        }
        rest = rest.substring(scheme + 3);
        int end = rest.length();
        for (char stop : new char[] {'/', '?', '#', ':'}) {
            int i = rest.indexOf(stop);
            if (i >= 0 && i < end) {
                end = i;
            }
        }
        rest = rest.substring(0, end);
        int at = rest.lastIndexOf('@');
        if (at >= 0) {
            rest = rest.substring(at + 1);
        }
        return rest;
    }

    // ---------------------------------------------------------------- parole

    /** Il nome di un pezzo, per chi legge. */
    public static String kindName(Kind kind, Lang lang) {
        switch (kind) {
            case LINK:
                return lang.pick("Indirizzo", "Address");
            case TEXT:
                return lang.pick("Testo", "Text");
            case WIFI:
                return lang.pick("Rete Wi-Fi", "Wi-Fi network");
            case APP:
                return lang.pick("App da aprire", "App to open");
            case CONTACT:
                return lang.pick("Contatto", "Contact");
            case MEDIA:
                return lang.pick("Dati", "Data");
            default:
                return lang.pick("Altro", "Other");
        }
    }

    /** Che cosa farebbe il pezzo se il telefono lo seguisse da solo; vuoto se nulla. */
    public static String warning(Kind kind, Lang lang) {
        switch (kind) {
            case LINK:
                return lang.pick("Non l'ho aperto: aprilo solo se sai di chi è.",
                    "I did not open it: open it only if you know whose it is.");
            case WIFI:
                return lang.pick("Chiederebbe al telefono di collegarsi a questa rete. "
                    + "La password, se c'è, non la mostro.",
                    "It would ask the phone to join this network. "
                    + "I do not show the password, if there is one.");
            case APP:
                return lang.pick("Chiederebbe al telefono di aprire o installare questa app.",
                    "It would ask the phone to open or install this app.");
            case CONTACT:
                return lang.pick("Chiederebbe di salvare un contatto.",
                    "It would ask to save a contact.");
            default:
                return "";
        }
    }
}
