package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Elemento XML, quanto basta per leggere le risposte di una telecamera o di un router. Sta al
 * posto di un parser vero perché non segue DTD né entità esterne, e perché regge gli errori
 * comuni, come una "&" non codificata in un indirizzo. I nomi sono senza prefisso: ogni marca usa
 * i suoi. Profondità e numero degli elementi hanno un limite: chi risponde può essere ostile.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Xml {

    private static final int MAX_DEPTH = 64;
    private static final int MAX_NODES = 20000;
    private static final int MAX_TAG = 4096;
    // Si comincia solo a inizio parola e senza ripensamenti: altrimenti un tag ostile, fatto di
    // una sola parola lunghissima, terrebbe occupato il telefono per diversi secondi
    private static final Pattern ATTRIBUTE = Pattern.compile(
        "(?<![^\\s=/\"'])([^\\s=/\"']++)\\s*+=\\s*+(\"[^\"]*\"|'[^']*')");
    private static final Pattern ENTITY =
        Pattern.compile("&(amp|lt|gt|quot|apos|#[0-9]{1,6}|#x[0-9a-fA-F]{1,5});");

    private final String name;
    private final Map<String, String> attributes = new HashMap<String, String>();
    private final List<Xml> children = new ArrayList<Xml>();
    private final StringBuilder text = new StringBuilder();

    private Xml(String name) {
        this.name = name;
    }

    /** Legge un testo XML in una passata sola. Ciò che è scritto male viene saltato. */
    static Xml parse(String xml) {
        Xml root = new Xml("");
        List<Xml> open = new ArrayList<Xml>();
        open.add(root);
        int nodes = 0;
        int at = 0;
        while (at < xml.length() && nodes < MAX_NODES) {
            Xml current = open.get(open.size() - 1);
            int tag = xml.indexOf('<', at);
            if (tag < 0) {
                tag = xml.length();
            }
            current.text.append(unescape(xml.substring(at, tag)));
            int end;
            if (xml.startsWith("<![CDATA[", tag)) {
                end = endOf(xml, "]]>", tag);
                current.text.append(xml, Math.min(tag + 9, end - 3), end - 3);
            } else if (xml.startsWith("<!--", tag)) {
                end = endOf(xml, "-->", tag);
            } else if (xml.startsWith("<!", tag) || xml.startsWith("<?", tag)) {
                end = endOf(xml, ">", tag);
            } else {
                end = endOfTag(xml, tag);
                String body = "";
                if (end > tag + 2) {
                    body = xml.substring(tag + 1, end - 1);
                }
                if (body.startsWith("/")) {
                    close(open, localName(body.substring(1).trim()));
                } else if (!body.isEmpty()) {
                    Xml node = readTag(body);
                    nodes = nodes + 1;
                    current.children.add(node);
                    if (!body.endsWith("/") && open.size() < MAX_DEPTH) {
                        open.add(node);
                    }
                }
            }
            at = end;
        }
        return root;
    }

    /** Posizione dopo il segno cercato, oppure la fine del testo aumentata del segno. */
    private static int endOf(String xml, String mark, int from) {
        int found = xml.indexOf(mark, from);
        if (found < 0) {
            return xml.length() + mark.length();
        }
        return found + mark.length();
    }

    /** Posizione dopo la ">" che chiude il tag; quelle fra apici non contano. */
    private static int endOfTag(String xml, int from) {
        char quote = 0;
        for (int at = from; at < xml.length(); at++) {
            char letter = xml.charAt(at);
            if (quote != 0) {
                if (letter == quote) {
                    quote = 0;
                }
            } else if (letter == '"' || letter == '\'') {
                quote = letter;
            } else if (letter == '>') {
                return at + 1;
            }
        }
        return xml.length() + 1;
    }

    private static void close(List<Xml> open, String name) {
        for (int index = open.size() - 1; index > 0; index--) {
            if (open.get(index).name.equals(name)) {
                open.subList(index, open.size()).clear();
                return;
            }
        }
    }

    private static Xml readTag(String body) {
        int end = 0;
        while (end < body.length() && " \t\r\n/".indexOf(body.charAt(end)) < 0) {
            end = end + 1;
        }
        Xml node = new Xml(localName(body.substring(0, end)));
        if (body.length() <= MAX_TAG) {
            Matcher matcher = ATTRIBUTE.matcher(body.substring(end));
            while (matcher.find()) {
                String value = matcher.group(2);
                node.attributes.put(localName(matcher.group(1)),
                    unescape(value.substring(1, value.length() - 1)));
            }
        }
        return node;
    }

    private static String localName(String name) {
        return name.substring(name.indexOf(':') + 1);
    }

    /** Una "&" che non apre un'entità conosciuta resta com'è. */
    private static String unescape(String text) {
        if (text.indexOf('&') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        Matcher matcher = ENTITY.matcher(text);
        int from = 0;
        while (matcher.find()) {
            out.append(text, from, matcher.start());
            String code = matcher.group(1);
            if (code.startsWith("#x")) {
                out.appendCodePoint(Integer.parseInt(code.substring(2), 16));
            } else if (code.startsWith("#")) {
                out.appendCodePoint(Integer.parseInt(code.substring(1)));
            } else if (code.equals("amp")) {
                out.append('&');
            } else if (code.equals("lt")) {
                out.append('<');
            } else if (code.equals("gt")) {
                out.append('>');
            } else if (code.equals("quot")) {
                out.append('"');
            } else {
                out.append('\'');
            }
            from = matcher.end();
        }
        return out.append(text, from, text.length()).toString();
    }

    /** Tutti gli elementi con quel nome, a qualunque profondità. */
    List<Xml> all(String wanted) {
        List<Xml> found = new ArrayList<Xml>();
        collect(wanted, found);
        return found;
    }

    private void collect(String wanted, List<Xml> found) {
        for (Xml child : children) {
            if (child.name.equals(wanted)) {
                found.add(child);
            }
            child.collect(wanted, found);
        }
    }

    /** Il primo elemento con quel nome, oppure null. */
    Xml first(String wanted) {
        for (Xml child : children) {
            if (child.name.equals(wanted)) {
                return child;
            }
            Xml inner = child.first(wanted);
            if (inner != null) {
                return inner;
            }
        }
        return null;
    }

    /** Testo del primo elemento con quel nome, vuoto se manca. */
    String textOf(String wanted) {
        Xml node = first(wanted);
        if (node == null) {
            return "";
        }
        return node.text.toString().trim();
    }

    /** Come textOf, ma solo fra i figli diretti. */
    String childText(String wanted) {
        for (Xml child : children) {
            if (child.name.equals(wanted)) {
                return child.text.toString().trim();
            }
        }
        return "";
    }

    int numberOf(String wanted) {
        String digits = textOf(wanted);
        if (digits.matches("[0-9]{1,5}")) {
            return Integer.parseInt(digits);
        }
        return 0;
    }

    String attribute(String wanted) {
        String value = attributes.get(wanted);
        if (value == null) {
            return "";
        }
        return value;
    }

    String allText() {
        StringBuilder all = new StringBuilder(text);
        for (Xml child : children) {
            all.append(' ').append(child.allText());
        }
        return all.toString();
    }
}
