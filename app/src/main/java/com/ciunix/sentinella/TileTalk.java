package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Fa suonare un Tile della persona. Un Tile obbedisce solo a chi ha la sua chiave, che sta
 * nell'account di chi l'ha comprato: la persona la scrive qui, e con quella si firma ogni comando.
 * Senza chiave non si prova nulla, e una chiave sbagliata la dice il Tile.
 *
 * Qui ci sono solo i messaggi: chi li porta è Ringer. begin() dà il primo, hear() legge una
 * risposta e dà il prossimo, null quando c'è solo da aspettare.
 *
 * I codici vengono dalla «Tile Over-the-air API» nella documentazione dell'SDK nRF5 di Nordic; come
 * si firma e il comando del suono da node-tile (lesleyxyz, licenza MIT), che li ha provati su Tile
 * veri. Il numero del comando per smettere non è scritto da nessuna parte: si veda SONG_STOP.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
public class TileTalk {

    public static final UUID SERVICE = UUID.fromString("0000FEED-0000-1000-8000-00805F9B34FB");
    /** Dove il Tile ascolta. */
    public static final UUID COMMAND = UUID.fromString("9D410018-35D6-F4DD-BA60-E7BD8DC491C0");
    /** Da dove il Tile parla. */
    public static final UUID ANSWER = UUID.fromString("9D410019-35D6-F4DD-BA60-E7BD8DC491C0");

    /** A che punto è il dialogo. */
    public enum State {
        TALKING,
        RINGING,
        /** Ha smesso perché gliel'ho chiesto. */
        STOPPED,
        /** La chiave non è la sua. */
        WRONG_KEY,
        /** Ha detto di no, o qualcosa che non si capisce. */
        REFUSED
    }

    private static final int KEY_BYTES = 16;
    private static final int TOKEN_BYTES = 4;
    private static final int RANDOM_BYTES = 14;
    private static final int TILE_RANDOM_BYTES = 13;
    private static final int SIGNATURE_BYTES = 4;
    private static final int SIGNED_BYTES = 32;

    private static final int SONG = 0x05;
    private static final int OPEN = 0x10;
    private static final int READY = 0x12;
    private static final int AUTHENTICATE = 0x14;

    private static final int READY_ANSWER = 0x01;
    private static final int ERROR_ANSWER = 0x05;
    private static final int SONG_ANSWER = 0x07;
    private static final int OPEN_ANSWER = 0x12;
    private static final int CLOSE_ANSWER = 0x13;
    private static final int AUTHENTICATE_ANSWER = 0x15;
    /** Motivo di una chiusura: la firma non torna. */
    private static final int BAD_SIGNATURE = 0x01;

    /** Quanti byte al massimo accetto in un messaggio. */
    private static final int LARGEST = 0x13;
    private static final int SONG_PLAY = 0x02;
    /**
     * Dedotto: le risposte si chiamano «funzioni» (1), «suona» (2), «ha smesso» (3), e quella di
     * «suona» ha lo stesso numero del comando. Se un Tile non lo capisce, smette da solo.
     */
    private static final int SONG_STOP = 0x03;
    /** La musica con cui un Tile si fa trovare, al massimo del volume. */
    private static final int FIND = 0x01;
    private static final int LOUD = 0x03;

    private final byte[] key;
    /** Con chi sta parlando: lo scelgo io, e il Tile lo ripete finché non apre un canale. */
    private final byte[] token;
    private final byte[] random;
    /** La risposta che manca: le altre, o la stessa due volte, non contano. */
    private int awaited = 0;
    private int channel = 0;
    private byte[] session = null;
    /** Numero dell'ultimo messaggio firmato: il Tile rifiuta chi ne salta o ne ripete uno. */
    private long count = 0;
    private boolean asked = false;
    private State state = State.TALKING;

    public TileTalk(byte[] key) {
        this(key, fresh(TOKEN_BYTES), fresh(RANDOM_BYTES));
    }

    /** token e random scelti da chi prova. */
    TileTalk(byte[] key, byte[] token, byte[] random) {
        this.key = key;
        this.token = token;
        this.random = random;
    }

    /**
     * Lo stesso dialogo da capo, per un altro collegamento: chi ha già un canale aperto non
     * capirebbe più nessuna risposta.
     */
    public TileTalk again() {
        return new TileTalk(key);
    }

    private static byte[] fresh(int count) {
        byte[] bytes = new byte[count];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }

    /** La chiave come la dà l'account, in Base64; null se non può essere una chiave. */
    public static byte[] key(String typed) {
        try {
            byte[] found = Base64.getDecoder().decode(typed.trim());
            if (found.length == KEY_BYTES) {
                return found;
            }
        } catch (IllegalArgumentException notBase64) {
            // Non è una chiave: lo dice il null
        }
        return null;
    }

    public State state() {
        return state;
    }

    /** Vero da quando ho chiesto di suonare: da lì può aver suonato. */
    public boolean hasAsked() {
        return asked;
    }

    // ---------------------------------------------------------------- dialogo

    /** Il primo messaggio: mi presento. */
    public byte[] begin() {
        awaited = AUTHENTICATE_ANSWER;
        return open(AUTHENTICATE);
    }

    /** Legge ciò che il Tile ha detto, e dà il messaggio dopo; null se c'è solo da aspettare. */
    public byte[] hear(byte[] said) {
        byte[] answer = read(said);
        if (answer == null || state == State.WRONG_KEY || state == State.REFUSED) {
            return null;
        }
        int code = answer[0] & 0xFF;
        if (code == CLOSE_ANSWER) {
            if (answer.length > 1 && answer[1] == BAD_SIGNATURE) {
                state = State.WRONG_KEY;
            } else if (state == State.TALKING) {
                state = State.REFUSED;
            }
            return null;
        }
        if (code == ERROR_ANSWER) {
            if (state == State.TALKING) {
                state = State.REFUSED;
            }
            return null;
        }
        if (code != awaited) {
            return null;
        }
        if (code == AUTHENTICATE_ANSWER) {
            awaited = OPEN_ANSWER;
            return open(OPEN);
        }
        if (code == OPEN_ANSWER) {
            return enter(answer);
        }
        if (code == READY_ANSWER) {
            awaited = SONG_ANSWER;
            asked = true;
            return sign(SONG, SONG_PLAY, FIND, LOUD);
        }
        song(answer);
        return null;
    }

    private void song(byte[] answer) {
        int told = -1;
        if (answer.length > 1) {
            told = answer[1] & 0xFF;
        }
        if (told == SONG_PLAY) {
            state = State.RINGING;
        } else if (told == SONG_STOP) {
            state = State.STOPPED;
        } else if (state == State.TALKING) {
            state = State.REFUSED;
        }
    }

    /** Il messaggio che gli chiede di smettere, null se non sta suonando. */
    public byte[] stop() {
        if (session == null || !asked) {
            return null;
        }
        return sign(SONG, SONG_STOP);
    }

    /** Il Tile ha aperto un canale: da qui ogni messaggio è firmato con una chiave nuova. */
    private byte[] enter(byte[] answer) {
        if (answer.length < 2 + TILE_RANDOM_BYTES || answer[1] == 0) {
            state = State.REFUSED;
            return null;
        }
        channel = answer[1] & 0xFF;
        byte[] tileRandom = Arrays.copyOfRange(answer, 2, 2 + TILE_RANDOM_BYTES);
        session = Arrays.copyOf(hash(key,
            join(random, tileRandom, new byte[] {answer[1]}, token)), KEY_BYTES);
        awaited = READY_ANSWER;
        return sign(READY, LARGEST);
    }

    // ---------------------------------------------------------------- messaggi

    /** Un messaggio prima di avere un canale: va a tutti, con il nome che mi sono dato. */
    private byte[] open(int command) {
        return join(new byte[] {0}, token, new byte[] {(byte) command}, random);
    }

    private byte[] sign(int... message) {
        byte[] bytes = new byte[message.length];
        for (int index = 0; index < message.length; index++) {
            bytes[index] = (byte) message[index];
        }
        count = count + 1;
        byte[] number = new byte[8];
        for (int index = 0; index < number.length; index++) {
            number[index] = (byte) (count >> (8 * index));
        }
        byte[] signature = Arrays.copyOf(hash(session,
            join(number, new byte[] {1, (byte) bytes.length}, bytes)), SIGNATURE_BYTES);
        return join(new byte[] {(byte) channel}, bytes, signature);
    }

    /** Codice e contenuto di un messaggio per me; null se è per altri o è troppo corto. */
    private byte[] read(byte[] said) {
        if (channel == 0) {
            int head = 1 + TOKEN_BYTES;
            if (said.length <= head || said[0] != 0
                    || !Arrays.equals(Arrays.copyOfRange(said, 1, head), token)) {
                return null;
            }
            return Arrays.copyOfRange(said, head, said.length);
        }
        // Come il Tile firma le sue risposte non si sa: la firma si toglie, e non si controlla
        if (said.length < 2 + SIGNATURE_BYTES || (said[0] & 0xFF) != channel) {
            return null;
        }
        return Arrays.copyOfRange(said, 1, said.length - SIGNATURE_BYTES);
    }

    /** Il Tile conta sempre 32 byte: ciò che manca è zero, ciò che avanza non conta. */
    private static byte[] hash(byte[] key, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(Arrays.copyOf(data, SIGNED_BYTES));
        } catch (GeneralSecurityException missing) {
            // Ogni Android e ogni Java ce l'ha: non succede
            throw new IllegalStateException(missing);
        }
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }
}
