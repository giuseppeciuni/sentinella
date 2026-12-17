package com.ciunix.sentinella;

import java.util.ArrayList;
import java.util.List;

/** PROVVISORIO: arriva dall'agente router. Nessuna classe Android: tutto si collauda su un PC. */
public class RouterSteps {
    public enum Aim { PAUSE, BLOCK }
    public final String maker;
    public final List<String> steps = new ArrayList<String>();
    public final String app;

    RouterSteps(String maker, String app) {
        this.maker = maker;
        this.app = app;
    }

    public static RouterSteps of(NetworkScanner.Device router, Aim aim, Lang lang) {
        RouterSteps how = new RouterSteps("", "");
        how.steps.add(lang.pick("Apri la pagina del router ed entra con la sua password.",
            "Open the router's page and log in with its password."));
        how.steps.add(lang.pick("Cerca l'elenco dei dispositivi collegati.",
            "Look for the list of connected devices."));
        how.steps.add(lang.pick("Trova l'indirizzo scritto qui sopra e tocca la voce che lo "
            + "blocca.", "Find the address written above and tap the item that blocks it."));
        return how;
    }
}
