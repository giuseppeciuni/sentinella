package com.ciunix.sentinella;

import java.util.Arrays;

/**
 * Il dialogo con un Tile. I primi controlli usano le risposte note di python-tile-ble (joostlek,
 * MIT): la stessa chiave, gli stessi numeri casuali, gli stessi byte. Il collegamento intero, con
 * un Tile finto che rifà ogni firma per conto suo, sta nel laboratorio (TileLab).
 */
public class TileTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean good) {
        if (good) {
            passed = passed + 1;
            System.out.println("OK   " + name);
        } else {
            failed = failed + 1;
            System.out.println("FAIL " + name);
        }
    }

    private static byte[] hex(String text) {
        return RemoteButton.read(text, false);
    }

    private static byte[] filled(int value, int count) {
        byte[] bytes = new byte[count];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }

    private static byte[] join(byte[]... parts) {
        byte[] all = new byte[0];
        for (byte[] part : parts) {
            int from = all.length;
            all = Arrays.copyOf(all, from + part.length);
            System.arraycopy(part, 0, all, from, part.length);
        }
        return all;
    }

    private static final byte[] KEY = hex("00 01 02 03 04 05 06 07 08 09 0A 0B 0C 0D 0E 0F");
    private static final byte[] TOKEN = hex("01 02 03 04");
    private static final byte[] NOISE = filled(0, 4);

    private static TileTalk talk(byte[] key) {
        return new TileTalk(key, TOKEN, filled(0xAA, 14));
    }

    /** Porta il dialogo fino a prima della richiesta di suonare. */
    private static byte[] opened(TileTalk talk) {
        talk.begin();
        talk.hear(join(hex("00 01 02 03 04 15"), filled(1, 14)));
        return talk.hear(join(hex("00 01 02 03 04 12 03"), filled(0xBB, 13)));
    }

    private static void testKnownAnswers() {
        TileTalk talk = talk(KEY);
        check("Mi presento", Arrays.equals(talk.begin(),
            join(hex("00 01 02 03 04 14"), filled(0xAA, 14))));
        check("Poi chiedo un canale", Arrays.equals(
            talk.hear(join(hex("00 01 02 03 04 15"), filled(1, 14))),
            join(hex("00 01 02 03 04 10"), filled(0xAA, 14))));
        check("La prima firma è quella nota", Arrays.equals(
            talk.hear(join(hex("00 01 02 03 04 12 03"), filled(0xBB, 13))),
            hex("03 12 13 E6 B6 99 CE")));
        check("Finché non ha risposto non ho chiesto di suonare", !talk.hasAsked()
            && talk.state() == TileTalk.State.TALKING);
        byte[] song = talk.hear(join(hex("03 01 0E"), filled(0, 7), NOISE));
        check("Chiedo di suonare, una volta", song != null && song.length == 9
            && Arrays.equals(Arrays.copyOf(song, 5), hex("03 05 02 01 03")) && talk.hasAsked()
            && talk.hear(join(hex("03 01 0E"), filled(0, 7), NOISE)) == null);
        check("Non dico che suona prima del suo sì", talk.state() == TileTalk.State.TALKING);
        talk.hear(join(hex("03 07 02"), NOISE));
        check("Suona", talk.state() == TileTalk.State.RINGING);
        byte[] stop = talk.stop();
        check("Gli chiedo di smettere", stop != null && stop.length == 7
            && Arrays.equals(Arrays.copyOf(stop, 3), hex("03 05 03")));
        talk.hear(join(hex("03 07 03"), NOISE));
        check("Ha smesso", talk.state() == TileTalk.State.STOPPED);
    }

    private static void testRefusals() {
        TileTalk wrong = talk(filled(9, 16));
        opened(wrong);
        wrong.hear(join(hex("03 13 01"), filled(5, 8), NOISE));
        check("Chiave sbagliata: lo dice il Tile", wrong.state() == TileTalk.State.WRONG_KEY
            && !wrong.hasAsked() && wrong.stop() == null);

        TileTalk refused = talk(KEY);
        opened(refused);
        refused.hear(join(hex("03 01 0E"), filled(0, 7), NOISE));
        refused.hear(join(hex("03 07 20 01"), NOISE));
        check("Un no è un no", refused.state() == TileTalk.State.REFUSED);

        TileTalk unsure = talk(KEY);
        opened(unsure);
        unsure.hear(join(hex("03 01 0E"), filled(0, 7), NOISE));
        unsure.hear(join(hex("03 07 02"), NOISE));
        unsure.stop();
        unsure.hear(join(hex("03 05 02 05"), NOISE));
        check("Se non capisce «smetti», sta ancora suonando",
            unsure.state() == TileTalk.State.RINGING);
    }

    private static void testHostile() {
        TileTalk talk = talk(KEY);
        talk.begin();
        check("Ciò che è per altri non conta",
            talk.hear(join(hex("00 FF FF FF 00 15"), filled(1, 14))) == null);
        boolean calm = true;
        byte[][] odd = {new byte[0], hex("00"), hex("00 01 02 03 04"), hex("03 07 02"),
            hex("00 01 02 03 04 12"), filled(0xFF, 600)};
        for (byte[] frame : odd) {
            calm = calm && talk.hear(frame) == null;
        }
        check("Messaggi rotti: nessuna risposta, nessun errore",
            calm && talk.state() == TileTalk.State.TALKING);
        talk.hear(join(hex("00 01 02 03 04 15"), filled(1, 14)));
        check("Un canale a metà è un no", talk.hear(hex("00 01 02 03 04 12 03 BB")) == null
            && talk.state() == TileTalk.State.REFUSED);
    }

    private static void testKey() {
        check("La chiave come la dà l'account",
            Arrays.equals(TileTalk.key(" AAECAwQFBgcICQoLDA0ODw== \n"), KEY));
        check("Ciò che non è una chiave", TileTalk.key("") == null
            && TileTalk.key("c2hvcnQ=") == null && TileTalk.key("la mia chiave") == null);
    }

    public static void main(String[] args) {
        testKnownAnswers();
        testRefusals();
        testHostile();
        testKey();
        System.out.println("Controlli superati: " + passed + ", falliti: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }
}
