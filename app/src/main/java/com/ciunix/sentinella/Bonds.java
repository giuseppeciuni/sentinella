package com.ciunix.sentinella;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Gli apparecchi accoppiati con il telefono, anche quando tacciono: Android li ricorda, e da
 * collegati di solito non si annunciano più. Senza questo elenco un apparecchio accoppiato e
 * silenzioso non avrebbe una scheda, e non si potrebbe né comandare né disaccoppiare.
 */
class Bonds {

    private static final String PREFIX = "ble:";

    private Bonds() {
    }

    static String keyOf(BluetoothDevice device) {
        return PREFIX + device.getAddress();
    }

    /** Tutti, in ordine di nome. Vuoto se il Bluetooth è spento o manca il permesso. */
    static List<BluetoothDevice> all(Context context) {
        List<BluetoothDevice> found = new ArrayList<BluetoothDevice>();
        try {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(context);
            if (adapter != null && adapter.getBondedDevices() != null) {
                found.addAll(adapter.getBondedDevices());
            }
            Collections.sort(found, new Comparator<BluetoothDevice>() {
                @Override
                public int compare(BluetoothDevice first, BluetoothDevice second) {
                    return nameOf(first).compareToIgnoreCase(nameOf(second));
                }
            });
        } catch (RuntimeException ignored) {
            // Permesso tolto in questo momento: non si può sapere
        }
        return found;
    }

    /** L'apparecchio accoppiato con questa chiave, null se non lo è. */
    static BluetoothDevice get(Context context, String key) {
        for (BluetoothDevice device : all(context)) {
            if (key.equals(keyOf(device))) {
                return device;
            }
        }
        return null;
    }

    /**
     * L'apparecchio con questa chiave, accoppiato o no: chi non si accoppia mai (certe strisce di
     * luci) si raggiunge dal suo indirizzo. Null se la chiave non è di un Bluetooth.
     */
    static BluetoothDevice reach(Context context, String key) {
        BluetoothDevice bonded = get(context, key);
        if (bonded != null || !key.startsWith(PREFIX)) {
            return bonded;
        }
        String address = key.substring(PREFIX.length());
        try {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(context);
            if (adapter == null || !BluetoothAdapter.checkBluetoothAddress(address)) {
                return null;
            }
            return adapter.getRemoteDevice(address);
        } catch (RuntimeException ignored) {
            // Bluetooth spento o permesso tolto in questo momento
            return null;
        }
    }

    private static String nameOf(BluetoothDevice device) {
        String name = device.getName();
        if (name == null) {
            return "";
        }
        return name;
    }

    /** Che tipo di apparecchio dice di essere, per BleRules.refusal; 0 se non lo dice. */
    static int classOf(BluetoothDevice device) {
        try {
            BluetoothClass declared = device.getBluetoothClass();
            if (declared != null) {
                return declared.getDeviceClass();
            }
        } catch (RuntimeException ignored) {
            // Permesso tolto in questo momento: non si può sapere
        }
        return 0;
    }

    /** La scheda di un apparecchio accoppiato che adesso tace; null se non è accoppiato. */
    static Verdict.Finding describe(Context context, String key, Lang lang) {
        BluetoothDevice device = get(context, key);
        if (device == null) {
            return null;
        }
        RadioRules.BleDevice quiet = new RadioRules.BleDevice();
        quiet.address = device.getAddress();
        try {
            quiet.name = NetworkScanner.clean(nameOf(device), 60);
            quiet.kind = device.getType();
        } catch (RuntimeException ignored) {
            // Permesso tolto in questo momento: resta l'indirizzo
        }
        quiet.bond = BluetoothDevice.BOND_BONDED;
        quiet.nameReason = RadioRules.suspiciousName(quiet.name);
        return Verdict.describePaired(quiet, lang);
    }

    /**
     * Chiede ad Android di dimenticarlo. Il comando c'è in ogni versione ma non è pubblico: se
     * un telefono non lo lascia usare la risposta è falso, e resta la pagina Bluetooth delle
     * impostazioni. Com'è andata lo dice l'avviso del cambio di stato.
     */
    static boolean remove(BluetoothDevice device) {
        try {
            Object answer = BluetoothDevice.class.getMethod("removeBond").invoke(device);
            return Boolean.TRUE.equals(answer);
        } catch (ReflectiveOperationException closed) {
            return false;
        } catch (RuntimeException denied) {
            return false;
        }
    }
}
