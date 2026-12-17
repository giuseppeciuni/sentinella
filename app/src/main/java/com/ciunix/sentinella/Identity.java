package com.ciunix.sentinella;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

import javax.net.ssl.KeyManager;
import javax.net.ssl.X509KeyManager;

/**
 * Il documento con cui il telefono si presenta a una TV con Android: una chiave RSA e un
 * certificato fatto in casa che la porta. La TV lo ricorda quando la persona scrive il codice, e
 * da allora ci riconosce.
 *
 * Il JDK non ha un'API pubblica per scrivere un certificato: il DER (X.690, RFC 5280) qui è fatto
 * a mano, con gli stessi campi che le TV già accettano da
 * https://github.com/tronikos/androidtvremote2.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Identity {

    private static final String NAME = "Sentinella";

    private static final int INTEGER = 0x02;
    private static final int BITS = 0x03;
    private static final int BYTES = 0x04;
    private static final int OBJECT = 0x06;
    private static final int UTF8 = 0x0C;
    private static final int DATE = 0x17;
    private static final int SEQUENCE = 0x30;
    private static final int SET = 0x31;

    final PrivateKey key;
    final X509Certificate certificate;

    private Identity(PrivateKey key, X509Certificate certificate) {
        this.key = key;
        this.certificate = certificate;
    }

    /** Ne fa uno nuovo. Su un telefono vecchio può volerci qualche secondo. */
    static Identity create() throws IOException {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            byte[] body = body(pair.getPublic().getEncoded());
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(pair.getPrivate());
            signature.update(body);
            byte[] whole = der(SEQUENCE, body, algorithm(),
                der(BITS, new byte[1], signature.sign()));
            return new Identity(pair.getPrivate(), certificate(whole));
        } catch (GeneralSecurityException error) {
            throw new IOException(error);
        }
    }

    /** Da tenere in memoria: contiene la chiave privata. */
    String save() throws IOException {
        try {
            Base64.Encoder encoder = Base64.getEncoder();
            return encoder.encodeToString(key.getEncoded()) + " "
                + encoder.encodeToString(certificate.getEncoded());
        } catch (GeneralSecurityException error) {
            throw new IOException(error);
        }
    }

    /** Rilegge ciò che ha scritto save(); null se non è intero. */
    static Identity read(String saved) {
        String[] halves = saved.split(" ");
        if (halves.length != 2) {
            return null;
        }
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(
                new PKCS8EncodedKeySpec(decoder.decode(halves[0])));
            return new Identity(key, certificate(decoder.decode(halves[1])));
        } catch (GeneralSecurityException | IllegalArgumentException broken) {
            return null;
        }
    }

    private static X509Certificate certificate(byte[] der) throws GeneralSecurityException {
        return (X509Certificate) CertificateFactory.getInstance("X.509")
            .generateCertificate(new ByteArrayInputStream(der));
    }

    // ---------------------------------------------------------------- certificato

    private static byte[] body(byte[] publicKey) {
        byte[] name = der(SEQUENCE, der(SET, der(SEQUENCE, id(0x55, 0x04, 0x03),
            der(UTF8, text(NAME)))));
        // Date larghe: certe TV hanno l'orologio sbagliato finché non vedono Internet
        byte[] dates = der(SEQUENCE, der(DATE, text("090101000000Z")),
            der(DATE, text("491231235959Z")));
        byte[] authority = der(SEQUENCE, id(0x55, 0x1D, 0x13),
            der(BYTES, der(SEQUENCE, der(0x01, bytes(0xFF)), der(INTEGER, bytes(0)))));
        byte[] other = der(SEQUENCE, id(0x55, 0x1D, 0x11),
            der(BYTES, der(SEQUENCE, der(0x82, text(NAME)))));
        return der(SEQUENCE, der(0xA0, der(INTEGER, bytes(2))), der(INTEGER, bytes(0x03, 0xE8)),
            algorithm(), name, dates, name, publicKey,
            der(0xA3, der(SEQUENCE, authority, other)));
    }

    /** SHA-256 con RSA. */
    private static byte[] algorithm() {
        return der(SEQUENCE, id(0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x0B),
            der(0x05));
    }

    private static byte[] id(int... numbers) {
        return der(OBJECT, bytes(numbers));
    }

    private static byte[] bytes(int... numbers) {
        byte[] data = new byte[numbers.length];
        for (int index = 0; index < numbers.length; index++) {
            data[index] = (byte) numbers[index];
        }
        return data;
    }

    private static byte[] text(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /** Un pezzo di DER: il tipo, la misura, e dentro gli altri pezzi uno dopo l'altro. */
    private static byte[] der(int tag, byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length = length + part.length;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        if (length > 0xFF) {
            out.write(0x82);
            out.write(length >> 8);
        } else if (length > 0x7F) {
            out.write(0x81);
        }
        out.write(length);
        for (byte[] part : parts) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- cifratura

    /** Ciò che serve a Tls per presentarsi con questo documento. */
    KeyManager[] managers() {
        return new KeyManager[] {new Own(this)};
    }

    /**
     * Offre sempre il nostro certificato. Quello di serie guarda di chi si fida la TV, non ci
     * trova chi ha firmato il nostro, e non manda nulla.
     */
    private static class Own implements X509KeyManager {
        private static final String ALIAS = "sentinella";
        private final Identity identity;

        Own(Identity identity) {
            this.identity = identity;
        }

        @Override
        public String chooseClientAlias(String[] types, Principal[] issuers, Socket socket) {
            if (types == null || Arrays.asList(types).contains("RSA")) {
                return ALIAS;
            }
            return null;
        }

        @Override
        public String chooseServerAlias(String type, Principal[] issuers, Socket socket) {
            return chooseClientAlias(new String[] {type}, issuers, socket);
        }

        @Override
        public String[] getClientAliases(String type, Principal[] issuers) {
            return new String[] {ALIAS};
        }

        @Override
        public String[] getServerAliases(String type, Principal[] issuers) {
            return new String[] {ALIAS};
        }

        @Override
        public X509Certificate[] getCertificateChain(String alias) {
            return new X509Certificate[] {identity.certificate};
        }

        @Override
        public PrivateKey getPrivateKey(String alias) {
            return identity.key;
        }
    }
}
