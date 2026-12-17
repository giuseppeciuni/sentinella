package com.ciunix.sentinella;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Connessioni cifrate con un apparecchio della rete di casa. Il suo certificato se l'è fatto da
 * sé: nessuna autorità lo garantisce, e qui si accetta quello che c'è. Perciò chi sta per mandare
 * un segreto, come il gettone di una TV, controlla prima con print() che sia lo stesso apparecchio
 * della volta prima.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
class Tls {

    private Tls() {
    }

    /** Accetta qualunque certificato: vedi il commento della classe. */
    private static class Anyone implements X509TrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String type) {
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String type) {
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    /**
     * Mette la cifratura sopra una connessione già aperta, entro il tempo dato. own: il nostro
     * certificato, null se l'apparecchio non lo chiede. Se non riesce chiude la connessione.
     */
    static SSLSocket over(Socket plain, InetAddress host, int port, KeyManager[] own,
                          int timeoutMs) throws IOException {
        try {
            plain.setSoTimeout(timeoutMs);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(own, new TrustManager[] {new Anyone()}, null);
            SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket(plain,
                host.getHostAddress(), port, true);
            // Una TV di dieci anni fa parla solo le versioni vecchie, che di serie sono spente
            List<String> versions = new ArrayList<String>();
            for (String version : socket.getSupportedProtocols()) {
                if (version.startsWith("TLS")) {
                    versions.add(version);
                }
            }
            socket.setEnabledProtocols(versions.toArray(new String[0]));
            socket.startHandshake();
            return socket;
        } catch (GeneralSecurityException error) {
            plain.close();
            throw new IOException(error);
        } catch (IOException error) {
            plain.close();
            throw error;
        } catch (RuntimeException error) {
            plain.close();
            throw new IOException(error);
        }
    }

    /** Impronta SHA-256 del certificato dell'apparecchio, in esadecimale. */
    static String print(SSLSocket socket) throws IOException {
        try {
            byte[] certificate = socket.getSession().getPeerCertificates()[0].getEncoded();
            byte[] print = MessageDigest.getInstance("SHA-256").digest(certificate);
            return Facts.hex(print, 0, print.length, print.length).replace(" ", "");
        } catch (GeneralSecurityException error) {
            throw new IOException(error);
        }
    }
}
