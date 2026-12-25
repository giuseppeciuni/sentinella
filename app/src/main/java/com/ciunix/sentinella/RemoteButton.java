package com.ciunix.sentinella;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Un pulsante fatto dalla persona: come si chiama, a che funzione dell'apparecchio parla e che cosa
 * le manda. Qui si legge il codice come lo si scrive a mano o lo si copia da un manuale, e si
 * salvano e rileggono i pulsanti di un apparecchio.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class RemoteButton {

    /** Quanti byte può avere un codice: di più non sono un comando. */
    static final int MAX_BYTES = 200;
    static final int MAX_NAME = 24;
    static final int MAX_BUTTONS = 40;
    /** Oltre, un pulsante salvato non si rilegge: NetCommand lo dice prima. */
    static final int MAX_TARGET = 300;
    /** Comandi in una sequenza: di più, chi la tocca non sa più che cosa sta partendo. */
    static final int MAX_STEPS = 8;
    /** Il target di una sequenza: nessuna funzione, e una versione vecchia non la manda. */
    static final String SEQUENCE = "seq";

    String name = "";
    /** Dove va: lo scrive BleRules.Function, SerialLink o NetCommand. */
    String target = "";
    byte[] code = new byte[0];
    /** Vero se il codice è stato scritto come testo: così lo si ritrova aprendo il pulsante. */
    boolean text = false;
    /** Per una sequenza, i nomi degli altri pulsanti nell'ordine in cui partono; se no vuoto. */
    List<String> steps = new ArrayList<String>();

    boolean isSequence() {
        return !steps.isEmpty();
    }

    /** Una sequenza nuova; null se i passi sono meno di due o il nome è vuoto. */
    static RemoteButton sequence(String name, List<String> steps) {
        RemoteButton found = new RemoteButton();
        found.name = shorten(name);
        found.target = SEQUENCE;
        for (String step : steps) {
            if (found.steps.size() < MAX_STEPS) {
                found.steps.add(shorten(step));
            }
        }
        if (found.name.isEmpty() || found.steps.size() < 2) {
            return null;
        }
        return found;
    }

    /**
     * I pulsanti che una sequenza manda, nell'ordine: solo quelli che ci sono ancora e non sono a
     * loro volta sequenze, perché una sequenza non ne faccia partire altre all'infinito.
     */
    static List<RemoteButton> stepsOf(RemoteButton sequence, List<RemoteButton> all) {
        List<RemoteButton> found = new ArrayList<RemoteButton>();
        for (String step : sequence.steps) {
            for (RemoteButton button : all) {
                if (button.name.equals(step) && !button.isSequence()) {
                    found.add(button);
                    break;
                }
            }
        }
        return found;
    }

    // ---------------------------------------------------------------- codice

    /**
     * Il codice scritto a mano; null se non si capisce o è troppo lungo.
     * asText falso: cifre esadecimali come si trovano nei manuali ("7E 00 04", "7e0004",
     * "0x7E, 0x00", "7E:00"). Vero: testo, con \r \n \t \\ e \x7E per ciò che non si scrive.
     */
    static byte[] read(String typed, boolean asText) {
        byte[] found;
        if (asText) {
            found = readText(typed);
        } else {
            found = readHex(typed);
        }
        if (found == null || found.length > MAX_BYTES) {
            return null;
        }
        return found;
    }

    private static byte[] readHex(String typed) {
        StringBuilder digits = new StringBuilder();
        for (String word : typed.trim().split("[\\s,;:._-]+")) {
            String part = word.toLowerCase(Locale.ROOT);
            if (part.startsWith("0x") || part.startsWith("\\x")) {
                part = readMarked(part.substring(2));
            }
            if (part == null || !part.matches("[0-9a-f]*") || part.length() % 2 != 0) {
                return null;
            }
            digits.append(part);
        }
        byte[] found = new byte[digits.length() / 2];
        for (int index = 0; index < found.length; index++) {
            found[index] = (byte) Integer.parseInt(
                digits.substring(index * 2, index * 2 + 2), 16);
        }
        return found;
    }

    /**
     * Ciò che segue un primo 0x o \x, dove altri possono stare attaccati: 0x10x2 sono i due byte
     * 1 e 2, non un 12. Null se fra due segni manca il numero, o è a metà.
     */
    private static String readMarked(String marked) {
        StringBuilder digits = new StringBuilder();
        for (String number : marked.split("0x|\\\\x", -1)) {
            if (number.length() == 1) {
                // 0x1 è un byte piccolo; un 1 nudo può essere un codice lasciato a metà
                digits.append('0');
            } else if (number.isEmpty() || number.length() % 2 != 0) {
                return null;
            }
            digits.append(number);
        }
        return digits.toString();
    }

    private static byte[] readText(String typed) {
        byte[] raw = typed.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[raw.length];
        int count = 0;
        for (int at = 0; at < raw.length; at++) {
            int value = raw[at];
            if (value == '\\') {
                if (at + 1 >= raw.length) {
                    return null;
                }
                at = at + 1;
                if (raw[at] == 'r') {
                    value = '\r';
                } else if (raw[at] == 'n') {
                    value = '\n';
                } else if (raw[at] == 't') {
                    value = '\t';
                } else if (raw[at] == '\\') {
                    value = '\\';
                } else if (raw[at] == 'x' && at + 2 < raw.length) {
                    int high = Character.digit(raw[at + 1], 16);
                    int low = Character.digit(raw[at + 2], 16);
                    if (high < 0 || low < 0) {
                        return null;
                    }
                    value = high * 16 + low;
                    at = at + 2;
                } else {
                    return null;
                }
            }
            out[count] = (byte) value;
            count = count + 1;
        }
        byte[] found = new byte[count];
        System.arraycopy(out, 0, found, 0, count);
        return found;
    }

    /** Il codice da mostrare nella casella dove si scrive: riletto dà gli stessi byte. */
    static String write(byte[] code, boolean asText) {
        if (!asText) {
            return Facts.hex(code, 0, code.length, MAX_BYTES);
        }
        StringBuilder out = new StringBuilder();
        for (byte one : code) {
            if (one == '\\') {
                out.append("\\\\");
            } else if (one == '\r') {
                out.append("\\r");
            } else if (one == '\n') {
                out.append("\\n");
            } else if (one >= 0x20 && one < 0x7F) {
                out.append((char) one);
            } else {
                out.append(String.format(Locale.ROOT, "\\x%02X", one & 0xFF));
            }
        }
        return out.toString();
    }

    /** Vero se sono tutti caratteri che si leggono: una risposta così si mostra come testo. */
    static boolean isReadable(byte[] code) {
        for (byte one : code) {
            if ((one < 0x20 || one == 0x7F) && one != '\r' && one != '\n' && one != '\t') {
                return false;
            }
        }
        return code.length > 0;
    }

    // ---------------------------------------------------------------- memoria

    /** Tutti i pulsanti di un apparecchio in un testo solo. */
    static String save(List<RemoteButton> buttons) {
        StringBuilder out = new StringBuilder("{\"v\":1,\"buttons\":[");
        String comma = "";
        for (RemoteButton button : buttons) {
            out.append(comma).append("{\"name\":").append(Json.quote(button.name))
                .append(",\"target\":").append(Json.quote(button.target))
                .append(",\"code\":\"").append(write(button.code, false))
                .append("\",\"text\":").append(button.text);
            if (button.isSequence()) {
                // Un campo in più: le versioni di prima lo saltano
                out.append(",\"steps\":[");
                String gap = "";
                for (String step : button.steps) {
                    out.append(gap).append(Json.quote(step));
                    gap = ",";
                }
                out.append(']');
            }
            out.append('}');
            comma = ",";
        }
        return out.append("]}").toString();
    }

    /** Vuoto se non c'è nulla o non si capisce; un pulsante rovinato si salta. */
    static List<RemoteButton> load(String saved) {
        List<RemoteButton> found = new ArrayList<RemoteButton>();
        Json list = Json.parse(saved).get("buttons");
        for (int index = 0; index < Math.min(list.size(), MAX_BUTTONS); index++) {
            Json item = list.at(index);
            byte[] code = read(item.get("code").text(), false);
            RemoteButton button = new RemoteButton();
            button.name = shorten(item.get("name").text());
            button.target = item.get("target").text();
            button.text = item.get("text").isTrue();
            Json steps = item.get("steps");
            for (int step = 0; step < Math.min(steps.size(), MAX_STEPS); step++) {
                String name = shorten(steps.at(step).text());
                if (!name.isEmpty()) {
                    button.steps.add(name);
                }
            }
            // Una sequenza è tale solo con il suo target: uno qualunque con dei passi non lo è
            if (!SEQUENCE.equals(button.target)) {
                button.steps.clear();
            }
            if (code != null && !button.name.isEmpty() && !button.target.isEmpty()
                    && button.target.length() <= MAX_TARGET
                    && (button.isSequence() || !SEQUENCE.equals(button.target))) {
                button.code = code;
                found.add(button);
            }
        }
        return found;
    }

    // ---------------------------------------------------------------- file

    /**
     * Il file che la persona esporta: il nome dell'apparecchio e i pulsanti come li scrive save,
     * con la sua versione. Mai ciò che apre un apparecchio (gettoni, chiavi): sta in RemoteStore.
     */
    static String exported(String device, List<RemoteButton> buttons) {
        return "{\"device\":" + Json.quote(device) + "," + save(buttons).substring(1);
    }

    /** Quanti pulsanti dice di avere un file, rovinati compresi. */
    static int countIn(String file) {
        return Json.parse(file).get("buttons").size();
    }

    /**
     * Aggiunge in fondo i pulsanti letti da un file, fino a MAX_BUTTONS, senza toccare quelli che
     * ci sono. Un nome già usato prende « (2)», e le sequenze del file lo seguono; una sequenza
     * con un passo rimasto fuori non entra, perché partirebbe il pulsante che qui ha quel nome.
     * Dice quanti ne ha aggiunti.
     */
    static int merge(List<RemoteButton> into, List<RemoteButton> incoming) {
        Map<String, String> renamed = new HashMap<String, String>();
        int added = 0;
        for (RemoteButton button : incoming) {
            if (button.isSequence() || into.size() >= MAX_BUTTONS) {
                continue;
            }
            String name = free(into, button.name);
            if (!renamed.containsKey(button.name)) {
                renamed.put(button.name, name);
            }
            button.name = name;
            into.add(button);
            added = added + 1;
        }
        for (RemoteButton sequence : incoming) {
            if (!sequence.isSequence() || into.size() >= MAX_BUTTONS) {
                continue;
            }
            List<String> steps = new ArrayList<String>();
            for (String step : sequence.steps) {
                if (renamed.containsKey(step)) {
                    steps.add(renamed.get(step));
                }
            }
            if (steps.size() == sequence.steps.size()) {
                sequence.steps = steps;
                sequence.name = free(into, sequence.name);
                into.add(sequence);
                added = added + 1;
            }
        }
        return added;
    }

    /** Il nome, o se è già usato lo stesso con « (2)», « (3)»... sempre dentro MAX_NAME. */
    private static String free(List<RemoteButton> all, String name) {
        String found = name;
        for (int number = 2; isUsed(all, found); number++) {
            String mark = " (" + number + ")";
            found = shorten(name.substring(0, Math.min(name.length(), MAX_NAME - mark.length()))
                + mark);
        }
        return found;
    }

    private static boolean isUsed(List<RemoteButton> all, String name) {
        for (RemoteButton button : all) {
            if (button.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Il nome come sta su un pulsante: una riga sola, non troppo lunga. */
    static String shorten(String name) {
        String tidy = name.replaceAll("\\s+", " ").trim();
        if (tidy.length() > MAX_NAME) {
            return tidy.substring(0, MAX_NAME).trim();
        }
        return tidy;
    }
}
