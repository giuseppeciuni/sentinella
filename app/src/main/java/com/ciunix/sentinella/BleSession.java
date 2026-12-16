package com.ciunix.sentinella;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.SparseArray;

import java.util.ArrayList;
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

    private final Map<String, RadioRules.BleDevice> seen =
        new HashMap<String, RadioRules.BleDevice>();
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
            device.seenAt = SystemClock.elapsedRealtime();
            int rssi = device.rssi;
            synchronized (seen) {
                RadioRules.BleDevice previous = seen.get(address);
                if (previous != null) {
                    merge(device, previous);
                }
                seen.put(address, device);
            }
            if (reader != null) {
                reader.onReading(address, rssi);
            }
        } catch (RuntimeException ignored) {
            // Annuncio malformato: lo scarto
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
