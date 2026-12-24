package com.ciunix.sentinella;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;

/**
 * Da dove passano le connessioni verso una telecamera. L'app le lega al Wi-Fi una per una:
 * senza, su una rete senza Internet Android le manderebbe sui dati mobili. Nel collaudo si usa
 * la rete del PC così com'è.
 * Nessuna classe Android: tutto si collauda su un PC.
 */
interface Link {

    /** Indirizzo di un nome, chiesto alla rete della telecamera. */
    InetAddress resolve(String host) throws IOException;

    /**
     * Vero se l'indirizzo sta nella stessa rete del telefono. Serve dove gli apparecchi di casa
     * hanno indirizzi pubblici, come in certe università.
     */
    default boolean isNear(InetAddress address) {
        return false;
    }

    /** L'indirizzo di tutta la rete del telefono (IPv4), per il Wake-on-LAN; null se non lo so. */
    default InetAddress everyone() {
        return null;
    }

    /** Connessione TCP già aperta, oppure un errore entro il tempo dato. */
    Socket tcp(InetAddress address, int port, int timeoutMs) throws IOException;

    /** Socket UDP pronto a spedire. */
    DatagramSocket udp() throws IOException;

    /** Richiesta HTTP preparata ma non ancora spedita. */
    HttpURLConnection http(URL url) throws IOException;
}
