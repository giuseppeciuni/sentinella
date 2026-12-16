package com.ciunix.sentinella;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Nome utente e password che l'utente ha scritto per la propria telecamera, e il modo di
 * presentarli quando la telecamera li chiede (Basic e Digest: RFC 7617, 7616 e la vecchia 2617).
 * Qui non si prova e non si indovina nulla: si risponde con ciò che l'utente ha scritto. Se non
 * basta, chi chiama si ferma.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Login {

    /** Nessuna credenziale scritta dall'utente. */
    static final Login NONE = new Login("", "");

    final String user;
    final String password;

    Login(String user, String password) {
        this.user = user;
        this.password = password;
    }

    boolean isEmpty() {
        return user.isEmpty() && password.isEmpty();
    }

    /**
     * Sceglie la richiesta di accesso più sicura fra quelle della telecamera (una o più
     * intestazioni WWW-Authenticate). Null se non ce n'è una che so soddisfare.
     */
    static Challenge choose(List<String> headers) {
        Challenge best = null;
        for (String header : headers) {
            for (Challenge challenge : parse(header)) {
                if (challenge.rank() > 0 && (best == null || challenge.rank() > best.rank())) {
                    best = challenge;
                }
            }
        }
        return best;
    }

    /** Legge una o più richieste di accesso scritte nella stessa intestazione. */
    private static List<Challenge> parse(String header) {
        List<Challenge> found = new ArrayList<Challenge>();
        Challenge current = null;
        int at = 0;
        while (at < header.length()) {
            int start = at;
            while (at < header.length() && " \t,=".indexOf(header.charAt(at)) < 0) {
                at = at + 1;
            }
            String word = header.substring(start, at);
            int next = skipSpaces(header, at);
            boolean field = next < header.length() && header.charAt(next) == '=';
            if (word.isEmpty()) {
                at = at + 1;
            } else if (!field) {
                // Una parola senza "=" apre una nuova richiesta: "Basic", "Digest"
                current = new Challenge(word);
                found.add(current);
            } else {
                at = skipSpaces(header, next + 1);
                int end;
                if (at < header.length() && header.charAt(at) == '"') {
                    at = at + 1;
                    end = at;
                    while (end < header.length() && header.charAt(end) != '"') {
                        if (header.charAt(end) == '\\') {
                            end = end + 1;
                        }
                        end = end + 1;
                    }
                    end = Math.min(end, header.length());
                } else {
                    end = at;
                    while (end < header.length() && " \t,".indexOf(header.charAt(end)) < 0) {
                        end = end + 1;
                    }
                }
                if (current != null) {
                    current.fields.put(word.toLowerCase(Locale.ROOT), header.substring(at, end));
                }
                at = end + 1;
            }
        }
        return found;
    }

    private static int skipSpaces(String text, int from) {
        int at = from;
        while (at < text.length() && (text.charAt(at) == ' ' || text.charAt(at) == '\t')) {
            at = at + 1;
        }
        return at;
    }

    /** Una richiesta di accesso della telecamera. */
    static class Challenge {
        private final String scheme;
        private final Map<String, String> fields = new HashMap<String, String>();
        private int uses = 0;

        private Challenge(String scheme) {
            this.scheme = scheme.toLowerCase(Locale.ROOT);
        }

        private String field(String name) {
            String value = fields.get(name);
            if (value == null) {
                return "";
            }
            return value;
        }

        /**
         * Vero se la telecamera dice solo che il suo codice è scaduto: la password non era
         * sbagliata e si può rispondere di nuovo.
         */
        boolean isStale() {
            return field("stale").equalsIgnoreCase("true");
        }

        /** Preferenza: Digest con SHA-256, Digest con MD5, Basic; 0 se non so rispondere. */
        private int rank() {
            if (scheme.equals("basic")) {
                return 1;
            }
            String algorithm = field("algorithm").toUpperCase(Locale.ROOT);
            boolean possible = scheme.equals("digest") && !field("nonce").isEmpty()
                && (field("qop").isEmpty() || offersAuth());
            if (possible && algorithm.startsWith("SHA-256")) {
                return 3;
            }
            if (possible && (algorithm.isEmpty() || algorithm.startsWith("MD5"))) {
                return 2;
            }
            return 0;
        }

        private boolean offersAuth() {
            for (String option : field("qop").split(",")) {
                if (option.trim().equalsIgnoreCase("auth")) {
                    return true;
                }
            }
            return false;
        }

        /** Valore dell'intestazione Authorization per una richiesta. */
        synchronized String answer(Login login, String method, String uri) {
            if (scheme.equals("basic")) {
                String pair = login.user + ":" + login.password;
                return "Basic " + Base64.getEncoder().encodeToString(
                    pair.getBytes(StandardCharsets.UTF_8));
            }
            uses = uses + 1;
            String algorithm = field("algorithm");
            String hash = "MD5";
            if (algorithm.toUpperCase(Locale.ROOT).startsWith("SHA-256")) {
                hash = "SHA-256";
            }
            byte[] random = new byte[8];
            new SecureRandom().nextBytes(random);
            String own = hex(random);
            String count = String.format(Locale.ROOT, "%08x", uses);
            String nonce = field("nonce");
            String realm = field("realm");
            String who = digest(hash, login.user + ":" + realm + ":" + login.password);
            if (algorithm.toLowerCase(Locale.ROOT).endsWith("-sess")) {
                who = digest(hash, who + ":" + nonce + ":" + own);
            }
            String what = digest(hash, method + ":" + uri);
            StringBuilder text = new StringBuilder("Digest username=\"");
            text.append(login.user.replace("\\", "\\\\").replace("\"", "\\\""));
            text.append("\", realm=\"").append(realm).append("\", nonce=\"").append(nonce);
            text.append("\", uri=\"").append(uri).append("\", response=\"");
            if (offersAuth()) {
                text.append(digest(hash, who + ":" + nonce + ":" + count + ":" + own + ":auth:"
                    + what));
                text.append("\", qop=auth, nc=").append(count).append(", cnonce=\"").append(own);
            } else {
                text.append(digest(hash, who + ":" + nonce + ":" + what));
            }
            text.append("\"");
            if (!algorithm.isEmpty()) {
                text.append(", algorithm=").append(algorithm);
            }
            if (!field("opaque").isEmpty()) {
                text.append(", opaque=\"").append(field("opaque")).append("\"");
            }
            return text.toString();
        }

        private static String digest(String algorithm, String text) {
            try {
                return hex(MessageDigest.getInstance(algorithm)
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
            } catch (NoSuchAlgorithmException error) {
                // MD5 e SHA-256 ci sono su ogni Android e su ogni Java
                throw new IllegalStateException(error);
            }
        }

        private static String hex(byte[] bytes) {
            StringBuilder text = new StringBuilder();
            for (byte part : bytes) {
                text.append(Character.forDigit((part >> 4) & 0xF, 16));
                text.append(Character.forDigit(part & 0xF, 16));
            }
            return text.toString();
        }
    }
}
