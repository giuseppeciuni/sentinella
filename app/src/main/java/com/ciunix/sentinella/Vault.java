package com.ciunix.sentinella;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Key;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Cifra la password di una telecamera con una chiave che sta nel Keystore di Android e da lì non
 * esce: chi copiasse i file dell'app non la leggerebbe. Qualche telefono ha un Keystore difettoso:
 * lì la password si salva com'è, nelle preferenze private, invece di negare la funzione.
 */
class Vault {

    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "sentinella-telecamere";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int TAG_BITS = 128;
    private static final int IV_BYTES = 12;
    /** Prima lettera del testo salvato: dice se il resto è cifrato o no. */
    private static final String SEALED = "c";
    private static final String PLAIN = "p";

    private Vault() {
    }

    /** Testo da salvare al posto di quello dato. */
    static String close(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] sealed = cipher.doFinal(bytes);
            if (iv.length == IV_BYTES) {
                byte[] all = Arrays.copyOf(iv, iv.length + sealed.length);
                System.arraycopy(sealed, 0, all, iv.length, sealed.length);
                return SEALED + Base64.getEncoder().encodeToString(all);
            }
        } catch (GeneralSecurityException ignored) {
            // Keystore inutilizzabile: vedi il commento della classe
        } catch (IOException ignored) {
            // Come sopra
        } catch (RuntimeException ignored) {
            // Alcuni telefoni segnalano così gli stessi guasti
        }
        return PLAIN + Base64.getEncoder().encodeToString(bytes);
    }

    /** Testo originale, oppure null se non si può più leggere: allora va richiesto all'utente. */
    static String open(String saved) {
        if (saved.isEmpty()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(saved.substring(1));
            if (saved.startsWith(PLAIN)) {
                return new String(bytes, StandardCharsets.UTF_8);
            }
            Cipher cipher = Cipher.getInstance(CIPHER);
            cipher.init(Cipher.DECRYPT_MODE, key(),
                new GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES));
            return new String(cipher.doFinal(bytes, IV_BYTES, bytes.length - IV_BYTES),
                StandardCharsets.UTF_8);
        } catch (GeneralSecurityException error) {
            return null;
        } catch (IOException error) {
            return null;
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** La chiave, creata la prima volta. */
    private static synchronized Key key() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        Key known = store.getKey(ALIAS, null);
        if (known != null) {
            return known;
        }
        KeyGenerator generator =
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build());
        return generator.generateKey();
    }
}
