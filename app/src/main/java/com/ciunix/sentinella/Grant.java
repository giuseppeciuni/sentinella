package com.ciunix.sentinella;

/**
 * Il gettone che una TV ci dà quando la persona accetta sullo schermo, ricordato insieme
 * all'impronta del certificato con cui la TV si è presentata. A chi ne mostra un altro non si
 * manda: potrebbe essere un altro apparecchio che ha preso quell'indirizzo, e si chiede di nuovo
 * il permesso. Senza cifratura l'impronta è vuota: un gettone avuto sotto cifratura non esce mai
 * in chiaro.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Grant {

    private final String print;
    private final String token;

    private Grant(String print, String token) {
        this.print = print;
        this.token = token;
    }

    /** name: il nome di chi lo usa, perché più modi di comandare dividono la stessa memoria. */
    static Grant read(Dialect.Memory memory, String name) {
        String saved = memory.get(name);
        if (saved == null || saved.indexOf(' ') < 0) {
            return new Grant("", "");
        }
        int split = saved.indexOf(' ');
        return new Grant(saved.substring(0, split), saved.substring(split + 1));
    }

    /** Il gettone, solo se chi lo riceve ha quell'impronta; altrimenti vuoto. */
    String tokenFor(String print) {
        if (this.print.equals(print)) {
            return token;
        }
        return "";
    }

    /** Vero se l'abbiamo avuto sotto cifratura: quella TV non si cerca più in chiaro. */
    boolean isSecure() {
        return !print.isEmpty();
    }

    /** Ciò che non ha la forma di un gettone non si salva: lo ha scritto la TV. */
    static void save(Dialect.Memory memory, String name, String print, String token) {
        if (token.matches("[!-~]{1,500}")) {
            memory.put(name, print + " " + token);
        }
    }
}
