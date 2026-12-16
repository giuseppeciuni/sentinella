package com.ciunix.sentinella;

/**
 * Simbolo che accompagna ogni cosa trovata: fa capire al volo di che cosa si tratta.
 * Qui c'è solo il significato, in parole semplici; il disegno è compito di Ui.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public enum Symbol {
    CAMERA("Telecamera", "Forse una telecamera",
        "Camera", "Maybe a camera"),
    MINI_CAMERA("Mini telecamera", "Forse una mini telecamera",
        "Mini camera", "Maybe a mini camera"),
    RECORDER("Videoregistratore", "Forse un videoregistratore",
        "Video recorder", "Maybe a video recorder"),
    DOORBELL("Videocitofono", "Forse un videocitofono",
        "Video doorbell", "Maybe a video doorbell"),
    SPEAKER("Altoparlante", "Forse un altoparlante",
        "Speaker", "Maybe a speaker"),
    TV("TV", "Forse una TV",
        "TV", "Maybe a TV"),
    BABY_MONITOR("Baby monitor", "Forse un baby monitor",
        "Baby monitor", "Maybe a baby monitor"),
    SMART("Dispositivo smart", "Forse un dispositivo smart",
        "Smart device", "Maybe a smart device"),
    VACUUM("Robot aspirapolvere", "Forse un robot aspirapolvere",
        "Robot vacuum", "Maybe a robot vacuum"),
    ROUTER("Router", "Forse un router o un ripetitore",
        "Router", "Maybe a router or an extender"),
    COMPUTER("Computer", "Forse un computer",
        "Computer", "Maybe a computer"),
    PHONE("Telefono o tablet", "Forse un telefono",
        "Phone or tablet", "Maybe a phone"),
    PRINTER("Stampante", "Forse una stampante",
        "Printer", "Maybe a printer"),
    CONSOLE("Console di gioco", "Forse una console di gioco",
        "Game console", "Maybe a game console"),
    STORAGE("Archivio di rete", "Forse un archivio di rete",
        "Network storage", "Maybe a network storage"),
    WATCH("Orologio o braccialetto", "Forse un orologio",
        "Watch or wristband", "Maybe a watch"),
    HEADPHONES("Cuffie o auricolari", "Forse delle cuffie",
        "Headphones or earbuds", "Maybe headphones"),
    TRACKER("Tracker", "Forse un tracker",
        "Tracker", "Maybe a tracker"),
    BLUETOOTH("Bluetooth", "Bluetooth",
        "Bluetooth", "Bluetooth"),
    WIFI("Rete Wi-Fi", "Rete Wi-Fi",
        "Wi-Fi network", "Wi-Fi network"),
    WIFI_CAMERA("Wi-Fi di una telecamera", "Forse il Wi-Fi di una telecamera",
        "A camera's Wi-Fi", "Maybe a camera's Wi-Fi"),
    WIFI_TRAP("Rete trappola", "Forse una rete trappola",
        "Trap network", "Maybe a trap network"),
    WIFI_OPEN("Rete senza password", "Rete senza password",
        "Network without a password", "Network without a password"),
    INTERCEPTION("Intercettazione", "Forse un'intercettazione",
        "Interception", "Maybe an interception"),
    UNKNOWN("Non identificato", "Non identificato",
        "Unidentified", "Unidentified");

    private final String label;
    private final String maybe;
    private final String labelEn;
    private final String maybeEn;

    Symbol(String label, String maybe, String labelEn, String maybeEn) {
        this.label = label;
        this.maybe = maybe;
        this.labelEn = labelEn;
        this.maybeEn = maybeEn;
    }

    /** Nome da mostrare quando il tipo è stato riconosciuto. */
    public String label(Lang lang) {
        return lang.pick(label, labelEn);
    }

    /** Nome da mostrare quando il tipo è solo un'ipotesi. */
    public String maybe(Lang lang) {
        return lang.pick(maybe, maybeEn);
    }

    /** Nome nel selettore del censimento: chi non rientra negli altri è «Altro». */
    public String choice(Lang lang) {
        if (this == UNKNOWN) {
            return lang.pick("Altro", "Other");
        }
        return label(lang);
    }

    /** Vero per tutto ciò che riprende: telecamere, videoregistratori, videocitofoni. */
    public boolean isCamera() {
        return this == CAMERA || this == MINI_CAMERA || this == RECORDER || this == DOORBELL;
    }

    /** Simboli fra cui l'utente sceglie quando censisce un dispositivo. */
    public static Symbol[] choices() {
        return new Symbol[] {
            PHONE, COMPUTER, TV, SPEAKER, PRINTER, ROUTER, SMART, CAMERA, DOORBELL, CONSOLE,
            STORAGE, VACUUM, WATCH, BABY_MONITOR, UNKNOWN
        };
    }

    /** Simbolo con questo nome, oppure UNKNOWN: i nomi arrivano da file salvati. */
    public static Symbol parse(String name) {
        for (Symbol symbol : values()) {
            if (symbol.name().equals(name)) {
                return symbol;
            }
        }
        return UNKNOWN;
    }
}
