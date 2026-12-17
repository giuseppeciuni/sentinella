package com.ciunix.sentinella;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Un messaggio protobuf, quanto basta per le TV con Android e per Cast: campi numerati, ognuno un
 * numero o un pezzo di dati. Un messaggio dentro un altro si legge solo quando lo si chiede,
 * perciò uno annidato mille volte non costa nulla.
 * Formato: https://protobuf.dev/programming-guides/encoding/
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Proto {

    private static final int MAX_FIELDS = 2000;

    private static class Field {
        final int number;
        final long value;
        /** Null se il campo è un numero. */
        final byte[] data;

        Field(int number, long value, byte[] data) {
            this.number = number;
            this.value = value;
            this.data = data;
        }
    }

    private final List<Field> fields = new ArrayList<Field>();

    // ---------------------------------------------------------------- scrittura

    Proto put(int number, long value) {
        fields.add(new Field(number, value, null));
        return this;
    }

    Proto put(int number, byte[] data) {
        fields.add(new Field(number, 0, data));
        return this;
    }

    Proto put(int number, String text) {
        return put(number, text.getBytes(StandardCharsets.UTF_8));
    }

    Proto put(int number, Proto message) {
        return put(number, message.bytes());
    }

    byte[] bytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Field field : fields) {
            if (field.data == null) {
                number(out, field.number << 3);
                number(out, field.value);
            } else {
                number(out, field.number << 3 | 2);
                number(out, field.data.length);
                out.write(field.data, 0, field.data.length);
            }
        }
        return out.toByteArray();
    }

    /** Il messaggio con davanti la sua misura, come lo vogliono le TV con Android. */
    byte[] framed() {
        byte[] data = bytes();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        number(out, data.length);
        out.write(data, 0, data.length);
        return out.toByteArray();
    }

    private static void number(ByteArrayOutputStream out, long value) {
        long left = value;
        while ((left & ~0x7FL) != 0) {
            out.write((int) (left & 0x7F | 0x80));
            left = left >>> 7;
        }
        out.write((int) left);
    }

    // ---------------------------------------------------------------- lettura

    /** Legge un messaggio intero; un errore se è scritto male. */
    static Proto parse(byte[] data) throws IOException {
        Proto message = new Proto();
        Reader reader = new Reader(data);
        while (reader.at < data.length) {
            long tag = reader.number();
            int number = (int) (tag >>> 3);
            if (number <= 0 || message.fields.size() >= MAX_FIELDS) {
                throw new IOException("Messaggio non valido");
            }
            switch ((int) (tag & 7)) {
                case 0:
                    message.put(number, reader.number());
                    break;
                case 1:
                    reader.take(8);
                    break;
                case 2:
                    message.put(number, reader.take(reader.number()));
                    break;
                case 5:
                    reader.take(4);
                    break;
                default:
                    throw new IOException("Messaggio non valido");
            }
        }
        return message;
    }

    private static class Reader {
        private final byte[] data;
        private int at = 0;

        Reader(byte[] data) {
            this.data = data;
        }

        long number() throws IOException {
            long value = 0;
            for (int shift = 0; shift < 64; shift = shift + 7) {
                int piece = take(1)[0];
                value = value | (piece & 0x7FL) << shift;
                if (piece >= 0) {
                    return value;
                }
            }
            throw new IOException("Messaggio non valido");
        }

        byte[] take(long length) throws IOException {
            if (length < 0 || length > data.length - at) {
                throw new IOException("Messaggio a metà");
            }
            byte[] piece = new byte[(int) length];
            System.arraycopy(data, at, piece, 0, piece.length);
            at = at + piece.length;
            return piece;
        }
    }

    boolean has(int number) {
        return last(number) != null;
    }

    /** Il valore di un campo, zero se manca. */
    long number(int number) {
        Field field = last(number);
        if (field == null) {
            return 0;
        }
        return field.value;
    }

    /** I dati di un campo, vuoti se manca. */
    byte[] data(int number) {
        Field field = last(number);
        if (field == null || field.data == null) {
            return new byte[0];
        }
        return field.data;
    }

    String text(int number) {
        return new String(data(number), StandardCharsets.UTF_8);
    }

    /** Il messaggio dentro un campo, vuoto se manca. */
    Proto message(int number) throws IOException {
        return parse(data(number));
    }

    /** Se un campo c'è più volte vale l'ultimo, come vuole il formato. */
    private Field last(int number) {
        Field found = null;
        for (Field field : fields) {
            if (field.number == number) {
                found = field;
            }
        }
        return found;
    }
}
