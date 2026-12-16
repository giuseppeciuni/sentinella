package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rimette insieme fotogrammi e audio dai pacchetti RTP di una telecamera: H.264 (RFC 6184),
 * H.265 (RFC 7798), AAC (RFC 3640) e G.711 (RFC 3551).
 * Le telecamere economiche rispettano poco le regole: qui si tollera ciò che si può capire lo
 * stesso e si scarta il resto, senza mai passare al decodificatore un fotogramma a metà.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Rtp {

    private static final byte[] START = {0, 0, 0, 1};
    /** Oltre questo un fotogramma non è un fotogramma: è un apparecchio che manda spazzatura. */
    private static final int MAX_UNIT = 8 * 1024 * 1024;
    private static final int MAX_PARAMETERS = 64;
    /** Dimensioni da dichiarare quando non si capiscono: il decodificatore poi si corregge. */
    private static final int[] USUAL_SIZE = {1920, 1080, 1, 1};

    private Rtp() {
    }

    /** Una traccia: riceve i pacchetti nell'ordine in cui arrivano. */
    abstract static class Track {
        final Rtsp.Listener listener;
        private final int payloadType;
        private final int clock;
        private boolean started = false;
        private int source = 0;
        private int lastSequence = 0;
        private int lastStamp = 0;
        private long ticks = 0;

        Track(Rtsp.Listener listener, int payloadType, int clock) {
            this.listener = listener;
            this.payloadType = payloadType;
            this.clock = Math.max(clock, 1);
        }

        /** Un pacchetto intero, intestazione compresa. Quelli malformati vengono ignorati. */
        final void packet(byte[] data, int length) {
            if (length < 12 || (data[0] & 0xC0) != 0x80) {
                return;
            }
            int sequence = number(data, 2, 2);
            boolean follows = sequence == ((lastSequence + 1) & 0xFFFF);
            if ((data[1] & 0x7F) != payloadType) {
                // Alcune marche infilano nello stesso canale pacchetti privati: non mi servono,
                // ma contano nella numerazione e saltarli non è una perdita
                if (started && follows && number(data, 8, 4) == source) {
                    lastSequence = sequence;
                }
                return;
            }
            int from = 12 + (data[0] & 0x0F) * 4;
            int to = length;
            if ((data[0] & 0x10) != 0) {
                if (from + 4 > length) {
                    return;
                }
                from = from + 4 + number(data, from + 2, 2) * 4;
            }
            if ((data[0] & 0x20) != 0) {
                to = to - (data[length - 1] & 0xFF);
            }
            if (from >= to) {
                return;
            }
            int stamp = number(data, 4, 4);
            boolean lost = started && !follows;
            boolean sameTime = started && stamp == lastStamp;
            if (started) {
                long step = stamp - lastStamp;
                // Un salto enorme vuol dire che la telecamera ha azzerato l'orologio
                if (Math.abs(step) > 10L * clock) {
                    step = clock / 25;
                }
                ticks = ticks + step;
            }
            started = true;
            source = number(data, 8, 4);
            lastSequence = sequence;
            lastStamp = stamp;
            payload(data, from, to, (data[1] & 0x80) != 0, sameTime, lost);
        }

        /** Istante del pacchetto attuale, spostato di un certo numero di campioni. */
        final long timeUs(int offset) {
            return (ticks + offset) * 1000000L / clock;
        }

        /**
         * Contenuto di un pacchetto. last: chiude il fotogramma; sameTime: stesso istante del
         * pacchetto di prima; lost: in mezzo se n'è perso almeno uno.
         */
        abstract void payload(byte[] data, int from, int to, boolean last, boolean sameTime,
                              boolean lost);
    }

    /** Numero senza segno in ordine di rete, da uno a quattro byte. */
    private static int number(byte[] data, int from, int size) {
        int value = 0;
        for (int index = from; index < from + size; index++) {
            value = (value << 8) | (data[index] & 0xFF);
        }
        return value;
    }

    // ---------------------------------------------------------------- video

    /** Ciò che H.264 e H.265 hanno in comune: pezzi da unire finché il fotogramma è intero. */
    private abstract static class Pictures extends Track {
        /** Parametri più recenti, per tipo e numero: servono davanti a ogni fotogramma chiave. */
        final Map<String, byte[]> parameters = new LinkedHashMap<String, byte[]>();
        /** Parametri arrivati dopo l'ultimo fotogramma consegnato. */
        private final ByteArrayOutputStream loose = new ByteArrayOutputStream();
        private final ByteArrayOutputStream unit = new ByteArrayOutputStream();
        private ByteArrayOutputStream fragment = null;
        private boolean hasPicture = false;
        private boolean key = false;
        private boolean damaged = false;
        private boolean announced = false;
        private int[] size = new int[0];
        private long unitTime = 0;
        /** Falso se la telecamera segna "fine" su ogni pezzo e non solo sull'ultimo. */
        private boolean trustLast = true;
        private boolean justClosed = false;

        Pictures(Rtsp.Listener listener, int payloadType, int clock) {
            super(listener, payloadType, clock);
        }

        @Override
        final void payload(byte[] data, int from, int to, boolean last, boolean sameTime,
                           boolean lost) {
            if (lost) {
                // Non so che cosa mancava: il pezzo in corso e il suo fotogramma non sono interi
                fragment = null;
                damaged = true;
            }
            if (!sameTime) {
                close();
                justClosed = false;
            }
            unitTime = timeUs(0);
            unpack(data, from, to);
            if (last && trustLast) {
                boolean complete = hasPicture || fragment != null;
                close();
                justClosed = complete;
            }
        }

        /** Divide un pacchetto nei pezzi che contiene. */
        abstract void unpack(byte[] data, int from, int to);

        /** Tipo di un pezzo, letto dalla sua intestazione. */
        abstract int typeOf(byte[] data, int from);

        /** Vero per i parametri (SPS, PPS, VPS): servono prima di qualunque immagine. */
        abstract boolean isParameter(int type);

        /** Vero se il pezzo contiene una parte dell'immagine. */
        abstract boolean isPicture(int type);

        /** Vero se da questa immagine si può cominciare a guardare. */
        abstract boolean isKey(byte[] data, int from, int to, int type);

        /** Vero se il pezzo è il primo della sua immagine. */
        abstract boolean opensPicture(byte[] data, int from, int to);

        /** Nome sotto cui ricordare un parametro: tipo e numero, se ne porta uno. */
        abstract String parameterName(byte[] data, int from, int to, int type);

        /** Formato ricavato dai parametri attuali, oppure null se non ci sono ancora tutti. */
        abstract Rtsp.Video describe();

        /** Primo frammento di un pezzo troppo grande per un pacchetto. */
        final void openFragment(byte[] header, byte[] data, int from, int to) {
            fragment = new ByteArrayOutputStream();
            fragment.write(header, 0, header.length);
            continueFragment(data, from, to);
        }

        final void continueFragment(byte[] data, int from, int to) {
            if (fragment == null) {
                // Manca l'inizio: ciò che segue non serve a nulla
                damaged = true;
                return;
            }
            fragment.write(data, from, to - from);
            if (fragment.size() > MAX_UNIT) {
                fragment = null;
                damaged = true;
            }
        }

        final void closeFragment() {
            if (fragment != null) {
                byte[] whole = fragment.toByteArray();
                fragment = null;
                piece(whole, 0, whole.length);
            }
        }

        /** Un pezzo intero, senza codice iniziale. */
        final void piece(byte[] data, int from, int to) {
            if (to - from < 2) {
                return;
            }
            int type = typeOf(data, from);
            if (!isPicture(type)) {
                // Certe telecamere mettono parametri e immagine in un pezzo solo, separati
                // dai codici iniziali che qui non dovrebbero esserci
                int next = startCode(data, from, to);
                if (next < to) {
                    int end = next;
                    while (end > from && data[end - 1] == 0) {
                        end = end - 1;
                    }
                    piece(data, from, end);
                    piece(data, next + 3, to);
                    return;
                }
            }
            if (isParameter(type)) {
                learn(Arrays.copyOfRange(data, from, to));
                append(loose, data, from, to);
            } else if (isPicture(type)) {
                boolean opens = opensPicture(data, from, to);
                if (opens && hasPicture && !trustLast) {
                    close();
                }
                if (!opens && !hasPicture) {
                    // Manca l'inizio. Se l'avevo appena consegnato, la telecamera segna la fine
                    // su ogni pezzo: da qui in poi quel segno non conta più
                    trustLast = trustLast && !justClosed;
                    damaged = true;
                }
                key = key || isKey(data, from, to, type);
                hasPicture = true;
                append(unit, data, from, to);
            }
        }

        private void append(ByteArrayOutputStream where, byte[] data, int from, int to) {
            if (where.size() + to - from > MAX_UNIT) {
                damaged = true;
                return;
            }
            where.write(START, 0, START.length);
            where.write(data, from, to - from);
        }

        /** Vero se dopo l'ultimo fotogramma sono arrivati dei parametri. */
        final boolean hasFreshParameters() {
            return loose.size() > 0;
        }

        /** Il fotogramma è finito: lo consegno, se è intero e se si può già guardare. */
        private void close() {
            // Alcune telecamere non segnano l'ultimo frammento
            closeFragment();
            if (!hasPicture) {
                // Solo parametri: restano in attesa dell'immagine che li usa. Se si era perso
                // qualcosa, riguardava un fotogramma che non consegnerò: il prossimo è sano
                damaged = false;
                return;
            }
            byte[] bytes = unit.toByteArray();
            boolean deliver = !damaged;
            boolean start = key;
            unit.reset();
            hasPicture = false;
            key = false;
            damaged = false;
            if (!deliver || (!announced && !start)) {
                return;
            }
            byte[] before = loose.toByteArray();
            if (start) {
                Rtsp.Video video = describe();
                if (video == null) {
                    return;
                }
                int[] now = {video.width, video.height, video.pixelWidth, video.pixelHeight};
                if (!Arrays.equals(now, size)) {
                    size = now;
                    listener.onVideoFormat(video);
                }
                announced = true;
                // Davanti a un fotogramma chiave vanno tutti, anche quelli già mandati
                before = new byte[0];
                for (byte[] part : video.setup) {
                    before = join(before, part);
                }
            }
            loose.reset();
            listener.onVideo(join(before, bytes), unitTime, start);
        }

        /** Ricorda un parametro, arrivato col video o scritto nella descrizione del flusso. */
        final void learn(byte[] piece) {
            if (piece.length < 2 || !isParameter(typeOf(piece, 0))) {
                return;
            }
            String name = parameterName(piece, 0, piece.length, typeOf(piece, 0));
            if (parameters.containsKey(name) || parameters.size() < MAX_PARAMETERS) {
                parameters.put(name, piece);
            }
        }

        /** Tutti i parametri con questo prefisso, ognuno con il suo codice iniziale. */
        final byte[] collect(String prefix) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            for (Map.Entry<String, byte[]> entry : parameters.entrySet()) {
                if (entry.getKey().startsWith(prefix)) {
                    all.write(START, 0, START.length);
                    all.write(entry.getValue(), 0, entry.getValue().length);
                }
            }
            return all.toByteArray();
        }

        final byte[] first(String prefix) {
            for (Map.Entry<String, byte[]> entry : parameters.entrySet()) {
                if (entry.getKey().startsWith(prefix)) {
                    return entry.getValue();
                }
            }
            return null;
        }
    }

    private static byte[] join(byte[] first, byte[] second) {
        byte[] all = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, all, first.length, second.length);
        return all;
    }

    /** Posizione del prossimo codice 00 00 01, oppure to se non ce n'è. */
    private static int startCode(byte[] data, int from, int to) {
        for (int index = from; index + 3 < to; index++) {
            if (data[index] == 0 && data[index + 1] == 0 && data[index + 2] == 1) {
                return index;
            }
        }
        return to;
    }

    /** H.264. I tipi: 1-5 immagine, 7 SPS, 8 PPS, 24 più pezzi insieme, 28 frammento. */
    static class H264 extends Pictures {

        H264(Rtsp.Listener listener, int payloadType, int clock, List<byte[]> known) {
            super(listener, payloadType, clock);
            for (byte[] piece : known) {
                learn(piece);
            }
        }

        @Override
        void unpack(byte[] data, int from, int to) {
            int type = typeOf(data, from);
            if (type == 24) {
                int at = from + 1;
                while (at + 2 < to) {
                    int length = number(data, at, 2);
                    at = at + 2;
                    piece(data, at, Math.min(at + length, to));
                    at = at + length;
                }
            } else if (type == 28 && to - from > 2) {
                int state = data[from + 1];
                if ((state & 0x80) != 0) {
                    byte[] header = {(byte) ((data[from] & 0xE0) | (state & 0x1F))};
                    openFragment(header, data, from + 2, to);
                } else {
                    continueFragment(data, from + 2, to);
                }
                if ((state & 0x40) != 0) {
                    closeFragment();
                }
            } else if (type > 0 && type < 24) {
                piece(data, from, to);
            }
        }

        @Override
        int typeOf(byte[] data, int from) {
            return data[from] & 0x1F;
        }

        @Override
        boolean isParameter(int type) {
            return type == 7 || type == 8;
        }

        @Override
        boolean isPicture(int type) {
            return type >= 1 && type <= 5;
        }

        @Override
        boolean isKey(byte[] data, int from, int to, int type) {
            if (type == 5) {
                return true;
            }
            if (type != 1) {
                return false;
            }
            // Alcune telecamere non mandano mai un IDR: va bene un'immagine completa (tipo I),
            // purché lo sia tutta (7) o la precedano i parametri
            Bits bits = new Bits(data, from + 1, Math.min(to, from + 12), true);
            bits.ue();
            int slice = bits.ue();
            return slice == 7 || (slice == 2 && hasFreshParameters());
        }

        @Override
        boolean opensPicture(byte[] data, int from, int to) {
            // Il primo numero è quello del primo blocco: zero si scrive con un solo bit a uno
            return (data[from + 1] & 0x80) != 0;
        }

        @Override
        String parameterName(byte[] data, int from, int to, int type) {
            if (type == 8) {
                return "8:" + new Bits(data, from + 1, Math.min(to, from + 12), true).ue();
            }
            return "7";
        }

        @Override
        Rtsp.Video describe() {
            byte[] sequence = first("7");
            byte[] pictures = collect("8");
            if (sequence == null || pictures.length == 0) {
                return null;
            }
            return new Rtsp.Video("H.264", "video/avc", sizeH264(sequence),
                new byte[][] {collect("7"), pictures});
        }
    }

    /** H.265. I tipi: 0-31 immagine (16-23 chiave), 32 VPS, 33 SPS, 34 PPS, 48 più pezzi, 49. */
    static class H265 extends Pictures {

        H265(Rtsp.Listener listener, int payloadType, int clock, List<byte[]> known) {
            super(listener, payloadType, clock);
            for (byte[] piece : known) {
                learn(piece);
            }
        }

        @Override
        void unpack(byte[] data, int from, int to) {
            if (to - from < 3) {
                return;
            }
            int type = typeOf(data, from);
            if (type == 48) {
                int at = from + 2;
                while (at + 2 < to) {
                    int length = number(data, at, 2);
                    at = at + 2;
                    piece(data, at, Math.min(at + length, to));
                    at = at + length;
                }
            } else if (type == 49) {
                int state = data[from + 2];
                if ((state & 0x80) != 0) {
                    byte[] header = {(byte) ((data[from] & 0x81) | ((state & 0x3F) << 1)),
                        data[from + 1]};
                    openFragment(header, data, from + 3, to);
                } else {
                    continueFragment(data, from + 3, to);
                }
                if ((state & 0x40) != 0) {
                    closeFragment();
                }
            } else if (type < 48) {
                piece(data, from, to);
            }
        }

        @Override
        int typeOf(byte[] data, int from) {
            return (data[from] >> 1) & 0x3F;
        }

        @Override
        boolean isParameter(int type) {
            return type >= 32 && type <= 34;
        }

        @Override
        boolean isPicture(int type) {
            return type < 32;
        }

        @Override
        boolean isKey(byte[] data, int from, int to, int type) {
            return type >= 16 && type <= 23;
        }

        @Override
        boolean opensPicture(byte[] data, int from, int to) {
            return to - from > 2 && (data[from + 2] & 0x80) != 0;
        }

        @Override
        String parameterName(byte[] data, int from, int to, int type) {
            if (type == 34) {
                return "34:" + new Bits(data, from + 2, Math.min(to, from + 12), true).ue();
            }
            return String.valueOf(type);
        }

        @Override
        Rtsp.Video describe() {
            byte[] sequence = first("33");
            if (first("32") == null || sequence == null || first("34") == null) {
                return null;
            }
            byte[] all = join(join(collect("32"), collect("33")), collect("34"));
            return new Rtsp.Video("H.265", "video/hevc", sizeH265(sequence),
                new byte[][] {all});
        }
    }

    // ---------------------------------------------------------------- audio

    private static final int[] AAC_RATES = {
        96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350
    };

    /**
     * Parametri per il decodificatore AAC: quelli scritti dalla telecamera in esadecimale, oppure
     * ricostruiti da frequenza e canali se mancano.
     */
    static byte[] aacConfig(String text, int rate, int channels) {
        if (text.length() >= 4 && text.length() % 2 == 0 && text.matches("[0-9A-Fa-f]+")) {
            byte[] config = new byte[text.length() / 2];
            for (int index = 0; index < config.length; index++) {
                config[index] = (byte) Integer.parseInt(
                    text.substring(index * 2, index * 2 + 2), 16);
            }
            return config;
        }
        int code = 8;
        for (int index = 0; index < AAC_RATES.length; index++) {
            if (AAC_RATES[index] == rate) {
                code = index;
            }
        }
        // Cinque bit di profilo (2, il più comune), quattro di frequenza, quattro di canali
        int bits = (2 << 11) | (code << 7) | (channels << 3);
        return new byte[] {(byte) (bits >> 8), (byte) bits};
    }

    /** AAC: ogni pacchetto comincia con le lunghezze dei blocchi che porta. */
    static class Aac extends Track {
        private static final int SAMPLES = 1024;
        private final int sizeBits;
        private final int indexBits;
        private final int deltaBits;
        private ByteArrayOutputStream pending = null;
        private int expected = 0;

        Aac(Rtsp.Listener listener, int payloadType, int clock, int[] lengths) {
            super(listener, payloadType, clock);
            this.sizeBits = lengths[0];
            this.indexBits = lengths[1];
            this.deltaBits = lengths[2];
        }

        @Override
        void payload(byte[] data, int from, int to, boolean last, boolean sameTime,
                     boolean lost) {
            if (lost || !sameTime) {
                pending = null;
            }
            if (sizeBits == 0) {
                deliver(data, from, to, 0);
                return;
            }
            if (to - from < 4) {
                return;
            }
            int headerBits = number(data, from, 2);
            int at = from + 2 + (headerBits + 7) / 8;
            if (at > to) {
                return;
            }
            Bits bits = new Bits(data, from + 2, at, false);
            int count = 0;
            int used = 0;
            int skip = indexBits;
            while (used + sizeBits + skip <= headerBits && at < to) {
                int length = bits.take(sizeBits);
                bits.take(skip);
                used = used + sizeBits + skip;
                skip = deltaBits;
                if (at + length > to) {
                    // Blocco più grande del pacchetto: il resto arriva nei prossimi
                    collect(data, at, to, length);
                    return;
                }
                deliver(data, at, at + length, count * SAMPLES);
                at = at + length;
                count = count + 1;
            }
        }

        private void collect(byte[] data, int from, int to, int length) {
            if (pending == null) {
                pending = new ByteArrayOutputStream();
                expected = length;
            }
            pending.write(data, from, to - from);
            if (pending.size() >= expected) {
                byte[] whole = pending.toByteArray();
                pending = null;
                deliver(whole, 0, whole.length, 0);
            }
        }

        private void deliver(byte[] data, int from, int to, int offset) {
            if (to > from) {
                listener.onAudio(Arrays.copyOfRange(data, from, to), timeUs(offset));
            }
        }
    }

    /** G.711: un byte per campione, da riportare ai 16 bit che il telefono sa suonare. */
    static class G711 extends Track {
        private final boolean european;

        /** european: vero per la variante A-law, falso per la µ-law. */
        G711(Rtsp.Listener listener, int payloadType, int clock, boolean european) {
            super(listener, payloadType, clock);
            this.european = european;
        }

        @Override
        void payload(byte[] data, int from, int to, boolean last, boolean sameTime,
                     boolean lost) {
            byte[] samples = new byte[(to - from) * 2];
            for (int index = from; index < to; index++) {
                int value;
                if (european) {
                    value = fromALaw(data[index]);
                } else {
                    value = fromMuLaw(data[index]);
                }
                samples[(index - from) * 2] = (byte) value;
                samples[(index - from) * 2 + 1] = (byte) (value >> 8);
            }
            listener.onAudio(samples, timeUs(0));
        }

        static int fromALaw(byte code) {
            int bits = (code ^ 0x55) & 0xFF;
            int exponent = (bits >> 4) & 0x07;
            int value = ((bits & 0x0F) << 4) + 8;
            if (exponent > 0) {
                value = (value + 0x100) << (exponent - 1);
            }
            if ((bits & 0x80) == 0) {
                return -value;
            }
            return value;
        }

        static int fromMuLaw(byte code) {
            int bits = ~code & 0xFF;
            int value = ((((bits & 0x0F) << 3) + 0x84) << ((bits >> 4) & 0x07)) - 0x84;
            if ((bits & 0x80) != 0) {
                return -value;
            }
            return value;
        }
    }

    // ---------------------------------------------------------------- dimensioni del video

    /** Legge numeri di qualunque lunghezza, un bit alla volta. */
    private static class Bits {
        private final byte[] data;
        private int at = 0;

        /** guarded: i parametri video hanno un byte 03 ovunque imiterebbero un codice iniziale. */
        Bits(byte[] source, int from, int to, boolean guarded) {
            byte[] plain = new byte[Math.max(to - from, 0)];
            int count = 0;
            int zeros = 0;
            for (int index = from; index < to; index++) {
                if (guarded && zeros >= 2 && source[index] == 3) {
                    zeros = 0;
                    continue;
                }
                plain[count] = source[index];
                count = count + 1;
                if (source[index] == 0) {
                    zeros = zeros + 1;
                } else {
                    zeros = 0;
                }
            }
            data = Arrays.copyOf(plain, count);
        }

        /** Finiti i dati restituisce zeri: chi legge controlla il risultato, non ogni passo. */
        int take(int count) {
            int value = 0;
            for (int index = 0; index < count; index++) {
                value = value << 1;
                if (at < data.length * 8) {
                    value = value | ((data[at >> 3] >> (7 - (at & 7))) & 1);
                }
                at = at + 1;
            }
            return value;
        }

        void skip(int count) {
            at = at + count;
        }

        /** Numero a lunghezza variabile (Exp-Golomb). */
        int ue() {
            int zeros = 0;
            while (zeros < 32 && take(1) == 0) {
                zeros = zeros + 1;
            }
            return (1 << zeros) - 1 + take(zeros);
        }

        int se() {
            int value = ue();
            if ((value & 1) == 0) {
                return -(value >> 1);
            }
            return (value + 1) >> 1;
        }

        boolean flag() {
            return take(1) == 1;
        }

        boolean isOver() {
            return at > data.length * 8;
        }
    }

    /** Larghezza, altezza e forma dei pixel scritte in un SPS H.264. */
    static int[] sizeH264(byte[] sequence) {
        Bits bits = new Bits(sequence, 1, sequence.length, true);
        int profile = bits.take(8);
        bits.skip(16);
        bits.ue();
        int chroma = 1;
        if (Arrays.binarySearch(RICH_PROFILES, profile) >= 0) {
            chroma = bits.ue();
            if (chroma == 3) {
                bits.skip(1);
            }
            bits.ue();
            bits.ue();
            bits.skip(1);
            if (bits.flag()) {
                skipScalingLists(bits, chroma);
            }
        }
        bits.ue();
        int order = bits.ue();
        if (order == 0) {
            bits.ue();
        } else if (order == 1) {
            bits.skip(1);
            bits.se();
            bits.se();
            int count = bits.ue();
            for (int index = 0; index < count && !bits.isOver(); index++) {
                bits.se();
            }
        }
        bits.ue();
        bits.skip(1);
        int width = (bits.ue() + 1) * 16;
        int rows = bits.ue() + 1;
        int fields = 2;
        if (bits.flag()) {
            fields = 1;
        } else {
            bits.skip(1);
        }
        int height = rows * 16 * fields;
        bits.skip(1);
        if (bits.flag()) {
            int stepX = 1;
            int stepY = fields;
            if (chroma == 1 || chroma == 2) {
                stepX = 2;
            }
            if (chroma == 1) {
                stepY = 2 * fields;
            }
            width = width - (bits.ue() + bits.ue()) * stepX;
            height = height - (bits.ue() + bits.ue()) * stepY;
        }
        if (bits.isOver()) {
            return USUAL_SIZE;
        }
        int[] pixel = {1, 1};
        if (bits.flag() && bits.flag()) {
            int shape = bits.take(8);
            if (shape == 255) {
                pixel[0] = bits.take(16);
                pixel[1] = bits.take(16);
            } else if (shape < PIXEL_SHAPES.length) {
                pixel = PIXEL_SHAPES[shape];
            }
        }
        return sensible(width, height, pixel, bits);
    }

    /** Profili che portano anche il formato del colore. In ordine, per la ricerca. */
    private static final int[] RICH_PROFILES = {
        44, 83, 86, 100, 110, 118, 122, 128, 134, 135, 138, 139, 244
    };

    /** Proporzioni dei pixel indicate con un numero (tabella E-1 dello standard). */
    private static final int[][] PIXEL_SHAPES = {
        {1, 1}, {1, 1}, {12, 11}, {10, 11}, {16, 11}, {40, 33}, {24, 11}, {20, 11}, {32, 11},
        {80, 33}, {18, 11}, {15, 11}, {64, 33}, {160, 99}, {4, 3}, {3, 2}, {2, 1}
    };

    private static void skipScalingLists(Bits bits, int chroma) {
        int lists = 8;
        if (chroma == 3) {
            lists = 12;
        }
        for (int list = 0; list < lists; list++) {
            if (!bits.flag()) {
                continue;
            }
            int entries = 64;
            if (list < 6) {
                entries = 16;
            }
            int last = 8;
            int next = 8;
            for (int index = 0; index < entries; index++) {
                if (next != 0) {
                    next = (last + bits.se() + 256) % 256;
                }
                if (next != 0) {
                    last = next;
                }
            }
        }
    }

    /** Larghezza e altezza scritte in un SPS H.265. La forma dei pixel lì è sempre quadrata. */
    static int[] sizeH265(byte[] sequence) {
        Bits bits = new Bits(sequence, 2, sequence.length, true);
        bits.skip(4);
        int layers = bits.take(3);
        bits.skip(1 + 88 + 8);
        boolean[] profiles = new boolean[8];
        boolean[] levels = new boolean[8];
        for (int layer = 0; layer < layers; layer++) {
            profiles[layer] = bits.flag();
            levels[layer] = bits.flag();
        }
        if (layers > 0) {
            bits.skip(2 * (8 - layers));
        }
        for (int layer = 0; layer < layers; layer++) {
            if (profiles[layer]) {
                bits.skip(88);
            }
            if (levels[layer]) {
                bits.skip(8);
            }
        }
        bits.ue();
        int chroma = bits.ue();
        if (chroma == 3) {
            bits.skip(1);
        }
        int width = bits.ue();
        int height = bits.ue();
        if (bits.flag()) {
            int stepX = 1;
            int stepY = 1;
            if (chroma == 1 || chroma == 2) {
                stepX = 2;
            }
            if (chroma == 1) {
                stepY = 2;
            }
            width = width - (bits.ue() + bits.ue()) * stepX;
            height = height - (bits.ue() + bits.ue()) * stepY;
        }
        if (bits.isOver()) {
            return USUAL_SIZE;
        }
        return sensible(width, height, new int[] {1, 1}, bits);
    }

    private static int[] sensible(int width, int height, int[] pixel, Bits bits) {
        if (width < 16 || height < 16 || width > 16384 || height > 16384) {
            return USUAL_SIZE;
        }
        if (bits.isOver() || pixel[0] <= 0 || pixel[1] <= 0) {
            return new int[] {width, height, 1, 1};
        }
        return new int[] {width, height, pixel[0], pixel[1]};
    }

    /** Divide i parametri scritti in Base64 nella descrizione del flusso. */
    static List<byte[]> pieces(String text) {
        List<byte[]> found = new ArrayList<byte[]>();
        for (String part : text.split(",")) {
            try {
                byte[] piece = Base64.getDecoder().decode(part.trim());
                if (piece.length > 1) {
                    found.add(piece);
                }
            } catch (IllegalArgumentException ignored) {
                // Scritto male: gli stessi parametri arriveranno dentro il video
            }
        }
        return found;
    }
}
