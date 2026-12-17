package com.ciunix.sentinella;

/**
 * I tasti di un telecomando, gli stessi per ogni marca: chi parla con l'apparecchio (Dialect) li
 * traduce nella sua lingua, la pagina li disegna a gruppi. Si mostrano solo quelli che
 * l'apparecchio accetta.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public enum RemoteKey {
    /** Un tasto solo che accende e spegne: chi non ha ON e OFF separati. */
    POWER(Group.POWER, "Accendi o spegni", "On or off"),
    ON(Group.POWER, "Accendi", "On"),
    OFF(Group.POWER, "Spegni", "Off"),

    WARMER(Group.CLIMATE, "Un grado in più", "One degree warmer"),
    COOLER(Group.CLIMATE, "Un grado in meno", "One degree cooler"),
    AUTO(Group.CLIMATE, "Automatico", "Auto"),
    COOL(Group.CLIMATE, "Freddo", "Cool"),
    HEAT(Group.CLIMATE, "Caldo", "Heat"),
    DRY(Group.CLIMATE, "Deumidifica", "Dry"),
    FAN(Group.CLIMATE, "Solo aria", "Fan only"),
    FAN_UP(Group.CLIMATE, "Più aria", "More air"),
    FAN_DOWN(Group.CLIMATE, "Meno aria", "Less air"),

    UP(Group.ARROWS, "Su", "Up"),
    DOWN(Group.ARROWS, "Giù", "Down"),
    LEFT(Group.ARROWS, "Sinistra", "Left"),
    RIGHT(Group.ARROWS, "Destra", "Right"),
    OK(Group.ARROWS, "OK", "OK"),
    BACK(Group.ARROWS, "Indietro", "Back"),
    HOME(Group.ARROWS, "Pagina iniziale", "Home"),
    MENU(Group.ARROWS, "Menu", "Menu"),
    INPUT(Group.ARROWS, "Ingresso", "Input"),

    VOLUME_UP(Group.VOLUME, "Alza il volume", "Volume up"),
    VOLUME_DOWN(Group.VOLUME, "Abbassa il volume", "Volume down"),
    MUTE(Group.VOLUME, "Togli o rimetti l'audio", "Mute or unmute"),
    CHANNEL_UP(Group.VOLUME, "Canale dopo", "Next channel"),
    CHANNEL_DOWN(Group.VOLUME, "Canale prima", "Previous channel"),

    PLAY(Group.MEDIA, "Riproduci", "Play"),
    PAUSE(Group.MEDIA, "Pausa", "Pause"),
    /** Un tasto solo che fa partire e mette in pausa: chi non ha PLAY e PAUSE separati. */
    PLAY_PAUSE(Group.MEDIA, "Riproduci o pausa", "Play or pause"),
    STOP(Group.MEDIA, "Ferma", "Stop"),
    PREVIOUS(Group.MEDIA, "Brano prima", "Previous track"),
    NEXT(Group.MEDIA, "Brano dopo", "Next track"),
    REWIND(Group.MEDIA, "Riavvolgi", "Rewind"),
    FORWARD(Group.MEDIA, "Avanti veloce", "Fast forward"),

    DIGIT_0(Group.DIGITS, "0", "0"),
    DIGIT_1(Group.DIGITS, "1", "1"),
    DIGIT_2(Group.DIGITS, "2", "2"),
    DIGIT_3(Group.DIGITS, "3", "3"),
    DIGIT_4(Group.DIGITS, "4", "4"),
    DIGIT_5(Group.DIGITS, "5", "5"),
    DIGIT_6(Group.DIGITS, "6", "6"),
    DIGIT_7(Group.DIGITS, "7", "7"),
    DIGIT_8(Group.DIGITS, "8", "8"),
    DIGIT_9(Group.DIGITS, "9", "9");

    /** Tasti che stanno insieme sulla pagina. */
    public enum Group { POWER, CLIMATE, ARROWS, VOLUME, MEDIA, DIGITS }

    public final Group group;
    private final String italian;
    private final String english;

    RemoteKey(Group group, String italian, String english) {
        this.group = group;
        this.italian = italian;
        this.english = english;
    }

    /** Che cosa fa, detto a chi legge o ascolta lo schermo. */
    public String label(Lang lang) {
        return lang.pick(italian, english);
    }

    /** Che cosa c'è scritto sul tasto quando non ha un disegno: corto, sta in un terzo di riga. */
    public String face(Lang lang) {
        switch (this) {
            case VOLUME_UP:
                return "Volume +";
            case VOLUME_DOWN:
                return "Volume −";
            case CHANNEL_UP:
                return lang.pick("Canale +", "Channel +");
            case CHANNEL_DOWN:
                return lang.pick("Canale −", "Channel −");
            case MUTE:
                return lang.pick("Muto", "Mute");
            case WARMER:
                return "+1°";
            case COOLER:
                return "−1°";
            case FAN_UP:
                return lang.pick("Aria +", "Air +");
            case FAN_DOWN:
                return lang.pick("Aria −", "Air −");
            default:
                return label(lang);
        }
    }

    /** Il tasto di una cifra da 0 a 9. */
    static RemoteKey digit(int number) {
        return values()[DIGIT_0.ordinal() + number];
    }
}
