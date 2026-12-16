package com.ciunix.sentinella;

import java.util.Locale;

/**
 * Lingua dei testi mostrati. L'italiano è la lingua di partenza; l'inglese è l'altra.
 * I testi dell'interfaccia stanno in res/values/strings.xml e res/values-en/strings.xml; questo
 * enum serve al motore, che non dipende da Android e quindi non può leggere quei file.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public enum Lang {
    IT, EN;

    /** Lingua da un codice come "it", "en", "en-US"; tutto il resto è italiano. */
    public static Lang of(String tag) {
        if (tag != null && tag.toLowerCase(Locale.ROOT).startsWith("en")) {
            return EN;
        }
        return IT;
    }

    public boolean isEnglish() {
        return this == EN;
    }

    /** Sceglie fra due testi già scritti. */
    public String pick(String italian, String english) {
        if (this == EN) {
            return english;
        }
        return italian;
    }
}
