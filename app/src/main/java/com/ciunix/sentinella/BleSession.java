package com.ciunix.sentinella;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Build;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.SparseArray;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Una sessione di ascolto degli annunci Bluetooth: per un controllo, oppure dal vivo per il
 * grafico a onde e per cercare a piedi la sorgente di un segnale.
 */
class BleSession extends ScanCallback {

    /** Riceve ogni singola lettura del segnale, appena arriva. */
    interface Reader {
        void onReading(String address, int rssi);
    }

    private static final int APPLE = 0x004C;
    private static final int[] TRACKER_SERVICES = {
        0xFCB2, 0xFEAA, 0xFD5A, 0xFEED, 0xFEEC, 0xFE33, 0xFA25
    };
    /** Peso di una lettura nuova rispetto alle precedenti: il segnale balla molto. */
    private static final double FRESH_WEIGHT = 0.35;

    /**
     * Quanti apparecchi si tengono al massimo. Chi annuncia indirizzi inventati a raffica
     * (succede, anche per disturbare) non deve far crescere la memoria senza fine.
     */
    private static final int MAX_SEEN = 400;
    /** Ogni quanto richiedere al servizio Bluetooth tipo e accoppiamento. */
    private static final long ASK_AGAIN_MS = 10000L;
    /** Byte di un annuncio che si tengono: un annuncio esteso arriva a 1650. */
    private static final int MAX_RAW = 1650;

    private final Map<String, RadioRules.BleDevice> seen =
        new HashMap<String, RadioRules.BleDevice>();
    /** L'oggetto di Android dell'ultimo annuncio: porta il tipo di indirizzo giusto. */
    private final Map<String, BluetoothDevice> remotes = new HashMap<String, BluetoothDevice>();
    /** Dal vivo conta il segnale di adesso; in un controllo, il più forte sentito. */
    private boolean live = false;
    private Reader reader = null;
    private BluetoothLeScanner scanner;
    private volatile boolean failed = false;

    /** Avvia l'ascolto per un controllo. Null se Bluetooth, permesso o posizione non bastano. */
    static BleSession start(Context context, boolean background) {
        return open(context, background, false, null);
    }

    /** Avvia l'ascolto dal vivo. Null se Bluetooth, permesso o posizione non bastano. */
    static BleSession startLive(Context context, Reader reader) {
        return open(context, false, true, reader);
    }

    private static BleSession open(Context context, boolean background, boolean live,
                                   Reader reader) {
        if (!Inspector.hasLocationPermission(context) || !Inspector.isLocationOn(context)) {
            return null;
        }
        try {
            BluetoothAdapter adapter = Inspector.bluetoothAdapter(context);
            if (adapter == null || !adapter.isEnabled()) {
                return null;
            }
            BleSession session = new BleSession();
            session.live = live;
            session.reader = reader;
            session.scanner = adapter.getBluetoothLeScanner();
            if (session.scanner == null) {
                return null;
            }
            int scanMode = ScanSettings.SCAN_MODE_LOW_LATENCY;
            List<ScanFilter> filters = null;
            if (background) {
                // A schermo spento Android consegna solo gli annunci che passano un filtro
                scanMode = ScanSettings.SCAN_MODE_BALANCED;
                filters = trackerFilters();
            }
            ScanSettings settings = new ScanSettings.Builder().setScanMode(scanMode).build();
            session.scanner.startScan(filters, settings, session);
            return session;
        } catch (RuntimeException error) {
            // Permesso negato o Bluetooth spento nel frattempo
            return null;
        }
    }

    private static List<ScanFilter> trackerFilters() {
        List<ScanFilter> filters = new ArrayList<ScanFilter>();
        // Messaggi Apple "Dov'è": primo byte 0x12
        filters.add(new ScanFilter.Builder().setManufacturerData(APPLE,
            new byte[] {0x12}, new byte[] {(byte) 0xFF}).build());
        for (int id : TRACKER_SERVICES) {
            ParcelUuid uuid = fullUuid(id);
            filters.add(new ScanFilter.Builder().setServiceData(uuid, new byte[0]).build());
            filters.add(new ScanFilter.Builder().setServiceUuid(uuid).build());
        }
        return filters;
    }

    /** Chi si è fatto sentire negli ultimi millisecondi indicati, senza fermare l'ascolto. */
    List<RadioRules.BleDevice> recent(long withinMs) {
        long now = SystemClock.elapsedRealtime();
        List<RadioRules.BleDevice> devices = new ArrayList<RadioRules.BleDevice>();
        synchronized (seen) {
            for (RadioRules.BleDevice device : seen.values()) {
                if (now - device.seenAt <= withinMs) {
                    devices.add(device);
                }
            }
        }
        return devices;
    }

    /** L'apparecchio di Android dell'ultimo annuncio sentito da quell'indirizzo, oppure null. */
    BluetoothDevice remote(String address) {
        synchronized (seen) {
            return remotes.get(address);
        }
    }

    /** Ferma l'ascolto e restituisce ciò che è stato sentito. Null se l'ascolto è fallito. */
    List<RadioRules.BleDevice> stop() {
        try {
            scanner.stopScan(this);
        } catch (RuntimeException ignored) {
            // Bluetooth spento nel frattempo
        }
        if (failed) {
            return null;
        }
        synchronized (seen) {
            return new ArrayList<RadioRules.BleDevice>(seen.values());
        }
    }

    @Override
    public void onScanResult(int callbackType, ScanResult result) {
        handle(result);
    }

    @Override
    public void onBatchScanResults(List<ScanResult> results) {
        for (ScanResult result : results) {
            handle(result);
        }
    }

    @Override
    public void onScanFailed(int errorCode) {
        failed = true;
    }

    private void handle(ScanResult result) {
        try {
            ScanRecord record = result.getScanRecord();
            if (record == null || result.getDevice() == null) {
                return;
            }
            Map<Integer, byte[]> serviceData = new HashMap<Integer, byte[]>();
            Map<ParcelUuid, byte[]> rawData = record.getServiceData();
            if (rawData != null) {
                for (Map.Entry<ParcelUuid, byte[]> entry : rawData.entrySet()) {
                    int id = shortId(entry.getKey());
                    if (id >= 0 && entry.getValue() != null) {
                        serviceData.put(id, entry.getValue());
                    }
                }
            }
            Set<Integer> serviceIds = new HashSet<Integer>();
            List<ParcelUuid> uuids = record.getServiceUuids();
            if (uuids != null) {
                for (ParcelUuid uuid : uuids) {
                    int id = shortId(uuid);
                    if (id >= 0) {
                        serviceIds.add(id);
                    }
                }
            }
            String address = result.getDevice().getAddress();
            String name = NetworkScanner.clean(record.getDeviceName(), 40);
            RadioRules.BleDevice device = RadioRules.classifyBle(address, name,
                result.getRssi(), record.getManufacturerSpecificData(APPLE),
                serviceData, serviceIds);
            RadioRules.applyMaker(device, companies(record));
            long now = SystemClock.elapsedRealtime();
            details(device, result, record);
            int rssi = device.rssi;
            RadioRules.BleDevice previous;
            synchronized (seen) {
                previous = seen.get(address);
            }
            ask(device, previous, result.getDevice(), now);
            synchronized (seen) {
                device.heard(rssi, now, previous);
                if (previous != null) {
                    merge(device, previous);
                }
                device.seenAt = now;
                seen.put(address, device);
                remotes.put(address, result.getDevice());
                if (seen.size() > MAX_SEEN) {
                    prune();
                }
            }
            if (reader != null) {
                reader.onReading(address, rssi);
            }
        } catch (RuntimeException ignored) {
            // Annuncio malformato: lo scarto
        }
    }

    /**
     * Ciò che l'annuncio porta oltre a nome e produttore: i byte e l'intestazione degli
     * annunci estesi.
     */
    private static void details(RadioRules.BleDevice device, ScanResult result,
                                ScanRecord record) {
        byte[] bytes = record.getBytes();
        if (bytes != null) {
            int length = usedLength(bytes);
            device.rawCut = length > MAX_RAW;
            device.raw = new byte[Math.min(length, MAX_RAW)];
            System.arraycopy(bytes, 0, device.raw, 0, device.raw.length);
            if (device.tracker == null) {
                device.beacon = RadioRules.beaconOf(device.raw);
            }
        }
        device.legacy = flag(result.isLegacy());
        device.connectable = flag(result.isConnectable());
        device.primaryPhy = result.getPrimaryPhy();
        device.secondaryPhy = result.getSecondaryPhy();
        if (result.getAdvertisingSid() != ScanResult.SID_NOT_PRESENT) {
            device.sid = result.getAdvertisingSid();
        }
        if (result.getTxPower() != ScanResult.TX_POWER_NOT_PRESENT) {
            device.txPower = result.getTxPower();
        }
        device.periodic = result.getPeriodicAdvertisingInterval();
        device.truncated = result.getDataStatus() == ScanResult.DATA_TRUNCATED;
    }

    /**
     * Tipo, accoppiamento e tipo di indirizzo si chiedono al servizio Bluetooth, e ogni domanda
     * costa: solo dal secondo annuncio (gli indirizzi inventati di solito ne mandano uno) e poi
     * ogni tanto.
     */
    private static void ask(RadioRules.BleDevice device, RadioRules.BleDevice previous,
                            BluetoothDevice remote, long now) {
        if (previous == null) {
            return;
        }
        if (previous.askedAt > 0 && now - previous.askedAt < ASK_AGAIN_MS) {
            device.kind = previous.kind;
            device.bond = previous.bond;
            device.addressType = previous.addressType;
            device.askedAt = previous.askedAt;
            return;
        }
        device.askedAt = now;
        try {
            device.kind = remote.getType();
            device.bond = remote.getBondState();
        } catch (RuntimeException ignored) {
            // Senza il permesso di collegarsi Android può rifiutare: restano sconosciuti
        }
        if (Build.VERSION.SDK_INT >= 35) {
            try {
                device.addressType = remote.getAddressType();
            } catch (RuntimeException | LinkageError ignored) {
                // Come sopra; su qualche Android 15 la funzione può mancare
            }
        }
    }

    /**
     * Lunghezza vera dei byte: gli annunci tradizionali arrivano allungati con zeri fino a 62.
     * Ciò che sta dopo uno zero resta, se non è tutto zero: chi guarda i byte li vuole tutti.
     */
    private static int usedLength(byte[] bytes) {
        int index = 0;
        while (index < bytes.length && bytes[index] != 0) {
            index = index + 1 + (bytes[index] & 0xFF);
        }
        int last = bytes.length;
        while (last > 0 && bytes[last - 1] == 0) {
            last = last - 1;
        }
        return Math.min(bytes.length, Math.max(index, last));
    }

    private static int flag(boolean value) {
        if (value) {
            return 1;
        }
        return 0;
    }

    /**
     * Riporta l'elenco a tre quarti: via chi tace da più tempo, e per ultimi tracker e nomi
     * sospetti, perché una raffica di indirizzi inventati non deve farli sparire.
     */
    private void prune() {
        List<RadioRules.BleDevice> order = new ArrayList<RadioRules.BleDevice>(seen.values());
        Collections.sort(order, new Comparator<RadioRules.BleDevice>() {
            @Override
            public int compare(RadioRules.BleDevice first, RadioRules.BleDevice second) {
                boolean firstCounts = first.tracker != null || first.nameReason != null;
                boolean secondCounts = second.tracker != null || second.nameReason != null;
                if (firstCounts != secondCounts) {
                    return Boolean.compare(firstCounts, secondCounts);
                }
                return Long.compare(first.seenAt, second.seenAt);
            }
        });
        for (int index = 0; index < order.size() - MAX_SEEN * 3 / 4; index++) {
            seen.remove(order.get(index).address);
            remotes.remove(order.get(index).address);
        }
    }

    /** Completa un annuncio con ciò che lo stesso dispositivo aveva detto prima. */
    private void merge(RadioRules.BleDevice device, RadioRules.BleDevice previous) {
        if (live) {
            device.rssi = (int) Math.round(previous.rssi
                + (device.rssi - previous.rssi) * FRESH_WEIGHT);
        } else {
            device.rssi = Math.max(device.rssi, previous.rssi);
        }
        if (device.name.isEmpty()) {
            device.name = previous.name;
        }
        if (device.nameReason == null) {
            device.nameReason = previous.nameReason;
        }
        if (device.maker.isEmpty()) {
            device.maker = previous.maker;
        }
        if (device.tracker == null) {
            device.tracker = previous.tracker;
        }
        if (device.ouiMaker.isEmpty()) {
            device.ouiMaker = previous.ouiMaker;
        }
    }

    /** Codici dei produttori presenti in un annuncio. */
    private static Set<Integer> companies(ScanRecord record) {
        Set<Integer> ids = new HashSet<Integer>();
        SparseArray<byte[]> data = record.getManufacturerSpecificData();
        if (data != null) {
            for (int index = 0; index < data.size(); index++) {
                ids.add(data.keyAt(index));
            }
        }
        return ids;
    }

    private static ParcelUuid fullUuid(int shortId) {
        return new ParcelUuid(new UUID(((long) shortId << 32) | 0x1000L, 0x800000805F9B34FBL));
    }

    /** Identificativo a 16 bit di un servizio Bluetooth standard, oppure -1. */
    private static int shortId(ParcelUuid parcel) {
        if (parcel == null) {
            return -1;
        }
        UUID uuid = parcel.getUuid();
        long high = uuid.getMostSignificantBits();
        boolean standard = uuid.getLeastSignificantBits() == 0x800000805F9B34FBL
            && (high & 0xFFFF0000FFFFFFFFL) == 0x0000000000001000L;
        if (!standard) {
            return -1;
        }
        return (int) ((high >>> 32) & 0xFFFF);
    }
}
