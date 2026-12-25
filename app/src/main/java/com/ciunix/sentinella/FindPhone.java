package com.ciunix.sentinella;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * «Trova il telefono» (FindMe): un servizio in primo piano piccolo, acceso solo finché la persona
 * ha scelto almeno un apparecchio. Offre il servizio Immediate Alert dello standard a chi è
 * collegato, e tiene un collegamento con autoConnect a ogni apparecchio scelto: quando è lontano
 * è il chip Bluetooth ad aspettarlo, non l'app, e quando torna si ricollega da sé. Senza il
 * servizio Android chiuderebbe l'app e con lei il collegamento e il nostro Immediate Alert.
 *
 * Il suono usa il flusso della sveglia (USAGE_ALARM): la suoneria in silenzioso non lo zittisce.
 * Si ferma con «Ferma» nella notifica, aprendo l'app, con un secondo tasto o dopo 30 secondi.
 */
public class FindPhone extends Service {

    private static final String TAG = "Sentinella";
    static final String ACTION_STOP = "com.ciunix.sentinella.FINDME_STOP";
    private static final String KEY_STATE = "findme";
    private static final String CHANNEL_QUIET = "findme";
    private static final String CHANNEL_RING = "findme_ring";
    private static final int QUIET_ID = 6400;
    private static final int RING_ID = 6401;
    private static final UUID REPLY_SWITCH = BleRules.id("2902");
    /** Vedi BleLink: un accoppiato darebbe subito l'elenco di funzioni che ricorda. */
    private static final long SETTLE_MS = 1600L;
    /** Vedi Ringer: fino ad Android 12 close() subito dopo la richiesta non chiude. */
    private static final long CLOSE_MS = 500L;
    private static final int RATE = 22050;
    private static final Object LOCK = new Object();

    /** Il servizio acceso, per «apri l'app e smette»; null se spento. */
    private static FindPhone running = null;
    /** Chi è collegato adesso: lo legge la scheda. Solo sul thread grafico. */
    private static final Set<String> LINKED = new HashSet<String>();

    private Handler main;
    private BluetoothGattServer server = null;
    private final Map<String, BluetoothGatt> links = new HashMap<String, BluetoothGatt>();
    /** La funzione del tasto con cui è stato aperto ogni collegamento. */
    private final Map<String, String> linkButtons = new HashMap<String, String>();
    private FindMe choices = new FindMe();
    private final FindMe.Bell bell = new FindMe.Bell();
    private AudioTrack siren = null;
    /** Il volume della sveglia prima del suono, da rimettere; -1 se non l'ho toccato. */
    private int oldVolume = -1;
    private BroadcastReceiver radio = null;

    // ---------------------------------------------------------------- scelta della persona

    static FindMe load(Context context) {
        return FindMe.parse(Inspector.preferences(context).getString(KEY_STATE, ""));
    }

    private static void save(Context context, FindMe findMe) {
        Inspector.preferences(context).edit().putString(KEY_STATE, findMe.serialize()).apply();
    }

    static boolean isOn(Context context, String key) {
        return load(context).isWatched(key);
    }

    static void setOn(Context context, String key, String name, boolean on) {
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            FindMe findMe = load(app);
            if (on) {
                findMe.watch(key, name);
            } else {
                findMe.unwatch(key);
            }
            save(app, findMe);
        }
        apply(app);
    }

    static void setButton(Context context, String key, String target) {
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            FindMe findMe = load(app);
            findMe.setButton(key, target);
            save(app, findMe);
        }
        apply(app);
    }

    /** Vero se adesso il collegamento con l'apparecchio è aperto. */
    static boolean isLinked(String key) {
        return LINKED.contains(key);
    }

    /**
     * Accende il servizio se c'è qualcosa da ascoltare, lo spegne se no. Da chiamare anche dopo
     * un riavvio del telefono.
     */
    static void apply(Context context) {
        Context app = context.getApplicationContext();
        Intent intent = new Intent(app, FindPhone.class);
        if (load(app).isEmpty()) {
            app.stopService(intent);
            return;
        }
        try {
            app.startForegroundService(intent);
        } catch (RuntimeException e) {
            // Il sistema può vietarlo in certi momenti: si riprova all'apertura dell'app
            Log.w(TAG, "Trova il telefono non parte: " + e);
        }
    }

    /** L'app si apre: chi la guarda ha trovato il telefono. */
    static void hush(Context context) {
        if (running != null) {
            running.quiet();
        }
    }

    // ---------------------------------------------------------------- servizio

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        main = new Handler(Looper.getMainLooper());
        choices = load(this);
        startForeground(QUIET_ID, listening());
        radio = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                // Bluetooth spento: tutto da riaprire quando torna
                closeAll();
                refresh();
            }
        };
        registerReceiver(radio, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Ogni startForegroundService chiede startForeground, anche a servizio già acceso
        startForeground(QUIET_ID, listening());
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            quiet();
        } else {
            refresh();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = null;
        quiet();
        if (radio != null) {
            try {
                unregisterReceiver(radio);
            } catch (RuntimeException ignored) {
                // Già tolto
            }
        }
        closeAll();
        super.onDestroy();
    }

    /** Apre ciò che manca e chiude ciò che non è più scelto. */
    private void refresh() {
        choices = load(this);
        if (choices.isEmpty()) {
            stopSelf();
            return;
        }
        BluetoothAdapter adapter = Inspector.bluetoothAdapter(this);
        if (adapter == null || adapter.getState() != BluetoothAdapter.STATE_ON) {
            closeAll();
            return;
        }
        try {
            openServer();
            for (String key : new ArrayList<String>(links.keySet())) {
                if (!choices.isWatched(key)
                        || !choices.buttonOf(key).equals(linkButtons.get(key))) {
                    release(links.remove(key));
                    linkButtons.remove(key);
                    LINKED.remove(key);
                }
            }
            for (String key : choices.keys()) {
                String address = Tethers.addressOf(key);
                if (links.containsKey(key) || !BluetoothAdapter.checkBluetoothAddress(address)) {
                    continue;
                }
                BluetoothDevice device = adapter.getRemoteDevice(address);
                // autoConnect: il chip aspetta l'apparecchio con il minimo consumo
                BluetoothGatt gatt = device.connectGatt(this, true, replies,
                    BluetoothDevice.TRANSPORT_LE);
                if (gatt != null) {
                    links.put(key, gatt);
                    linkButtons.put(key, choices.buttonOf(key));
                }
            }
        } catch (RuntimeException e) {
            // Permesso tolto o Bluetooth sparito adesso: ci riprova il prossimo cambio di stato
            Log.w(TAG, "Trova il telefono: " + e);
        }
    }

    private void openServer() {
        if (server != null) {
            return;
        }
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (manager == null) {
            return;
        }
        server = manager.openGattServer(this, door);
        if (server == null) {
            return;
        }
        BluetoothGattService alert = new BluetoothGattService(FindMe.ALERT_SERVICE,
            BluetoothGattService.SERVICE_TYPE_PRIMARY);
        // Lo standard la vuole senza risposta; qualche apparecchio scrive con risposta
        alert.addCharacteristic(new BluetoothGattCharacteristic(FindMe.ALERT_LEVEL,
            BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                | BluetoothGattCharacteristic.PROPERTY_WRITE,
            BluetoothGattCharacteristic.PERMISSION_WRITE));
        server.addService(alert);
    }

    private void closeAll() {
        for (String key : new ArrayList<String>(links.keySet())) {
            release(links.remove(key));
        }
        linkButtons.clear();
        LINKED.clear();
        if (server != null) {
            try {
                server.close();
            } catch (RuntimeException ignored) {
                // Bluetooth già spento
            }
            server = null;
        }
    }

    private void release(final BluetoothGatt old) {
        if (old == null) {
            return;
        }
        try {
            old.disconnect();
        } catch (RuntimeException ignored) {
            // Bluetooth spento o permesso tolto: close() va chiamato lo stesso
        }
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    old.close();
                } catch (RuntimeException ignored) {
                    // Non c'è più nulla da chiudere
                }
            }
        }, CLOSE_MS);
    }

    private String keyOf(BluetoothGatt gatt) {
        for (Map.Entry<String, BluetoothGatt> entry : links.entrySet()) {
            if (entry.getValue() == gatt) {
                return entry.getKey();
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- il nostro Immediate Alert

    private final BluetoothGattServerCallback door = new BluetoothGattServerCallback() {
        @Override
        public void onCharacteristicWriteRequest(final BluetoothDevice device, int requestId,
                                                 BluetoothGattCharacteristic characteristic,
                                                 final boolean preparedWrite,
                                                 boolean responseNeeded, final int offset,
                                                 byte[] value) {
            final UUID id = characteristic.getUuid();
            final byte[] copy = copy(value);
            if (responseNeeded && server != null) {
                try {
                    server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null);
                } catch (RuntimeException ignored) {
                    // Già scollegato
                }
            }
            main.post(new Runnable() {
                @Override
                public void run() {
                    written(device, id, preparedWrite, offset, copy);
                }
            });
        }
    };

    private void written(BluetoothDevice device, UUID id, boolean prepared, int offset,
                         byte[] value) {
        // Solo chi la persona ha scelto: un vicino collegato al telefono non lo fa suonare
        String key = "ble:" + device.getAddress();
        act(bell.written(choices, key, id, prepared, offset, value,
            SystemClock.elapsedRealtime()));
    }

    // ---------------------------------------------------------------- collegamenti

    private final BluetoothGattCallback replies = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(final BluetoothGatt gatt, int status,
                                            final int newState) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    changed(gatt, newState);
                }
            });
        }

        @Override
        public void onServicesDiscovered(final BluetoothGatt gatt, int status) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    discovered(gatt);
                }
            });
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt gatt,
                                            BluetoothGattCharacteristic item, byte[] value) {
            heard(gatt, item, copy(value));
        }

        @Override
        @SuppressWarnings("deprecation")
        public void onCharacteristicChanged(BluetoothGatt gatt,
                                            BluetoothGattCharacteristic item) {
            heard(gatt, item, copy(item.getValue()));
        }
    };

    private void changed(final BluetoothGatt gatt, int state) {
        String key = keyOf(gatt);
        if (key == null) {
            return;
        }
        try {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                LINKED.add(key);
                gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER);
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (keyOf(gatt) != null) {
                            gatt.discoverServices();
                        }
                    }
                }, SETTLE_MS);
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                LINKED.remove(key);
                // Lo stesso oggetto, con autoConnect: lo riprende il chip quando torna vicino
                gatt.connect();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Trova il telefono, collegamento: " + e);
        }
    }

    /** Le funzioni che notificano, per la scelta della persona; poi ascolta quella scelta. */
    @SuppressWarnings("deprecation")
    private void discovered(BluetoothGatt gatt) {
        String key = keyOf(gatt);
        if (key == null) {
            return;
        }
        List<String> offered = new ArrayList<String>();
        BluetoothGattCharacteristic button = null;
        String chosen = choices.buttonOf(key);
        for (BluetoothGattService service : gatt.getServices()) {
            List<UUID> seen = new ArrayList<UUID>();
            for (BluetoothGattCharacteristic item : service.getCharacteristics()) {
                int number = 0;
                for (UUID other : seen) {
                    if (other.equals(item.getUuid())) {
                        number = number + 1;
                    }
                }
                seen.add(item.getUuid());
                BleRules.Function function = new BleRules.Function(service.getUuid(),
                    item.getUuid(), number, item.getProperties());
                if (!function.can(BleRules.NOTIFY | BleRules.INDICATE)
                        || BleRules.limit(function) != BleRules.Limit.NONE) {
                    continue;
                }
                String target = FindMe.targetOf(service.getUuid(), item.getUuid(), number);
                offered.add(target);
                if (target.equals(chosen)) {
                    button = item;
                }
            }
        }
        synchronized (LOCK) {
            FindMe saved = load(this);
            saved.offer(key, offered);
            save(this, saved);
        }
        choices.offer(key, offered);
        if (button == null) {
            return;
        }
        BluetoothGattDescriptor reply = button.getDescriptor(REPLY_SWITCH);
        if (!gatt.setCharacteristicNotification(button, true) || reply == null) {
            return;
        }
        byte[] on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
        if ((button.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0) {
            on = BluetoothGattDescriptor.ENABLE_INDICATION_VALUE;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            gatt.writeDescriptor(reply, on);
        } else {
            reply.setValue(on);
            gatt.writeDescriptor(reply);
        }
    }

    private void heard(final BluetoothGatt gatt, final BluetoothGattCharacteristic item,
                       final byte[] value) {
        main.post(new Runnable() {
            @Override
            public void run() {
                String key = keyOf(gatt);
                BluetoothGattService service = item.getService();
                if (key == null || service == null) {
                    return;
                }
                int number = 0;
                for (BluetoothGattCharacteristic other : service.getCharacteristics()) {
                    if (other == item) {
                        break;
                    }
                    if (other.getUuid().equals(item.getUuid())) {
                        number = number + 1;
                    }
                }
                String target = FindMe.targetOf(service.getUuid(), item.getUuid(), number);
                act(bell.notified(choices, key, target, value, SystemClock.elapsedRealtime()));
            }
        });
    }

    private static byte[] copy(byte[] value) {
        if (value == null) {
            return new byte[0];
        }
        return value.clone();
    }

    // ---------------------------------------------------------------- suono

    private void act(FindMe.Act act) {
        if (act == FindMe.Act.RING) {
            ring();
        } else if (act == FindMe.Act.STOP) {
            quiet();
        }
    }

    private final Runnable timeout = new Runnable() {
        @Override
        public void run() {
            if (bell.expired(SystemClock.elapsedRealtime())) {
                quiet();
            } else if (bell.isRinging()) {
                main.postDelayed(this, 1000L);
            }
        }
    };

    private void ring() {
        AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        try {
            if (audio != null && oldVolume < 0) {
                // Il telefono è della persona e l'ha chiesto lei: per mezzo minuto la sveglia
                // al massimo, poi torna com'era
                oldVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM);
                audio.setStreamVolume(AudioManager.STREAM_ALARM,
                    audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
            }
        } catch (RuntimeException e) {
            // «Non disturbare» può vietare di cambiare il volume: suona con quello che c'è
            Log.w(TAG, "Volume della sveglia: " + e);
        }
        try {
            if (siren == null) {
                siren = build();
            }
            siren.play();
        } catch (RuntimeException e) {
            // Audio rifiutato: resta la notifica, che si vede e si sente con il suo canale
            Log.w(TAG, "Suono non riprodotto: " + e);
            drop();
        }
        buzz(true);
        notifyRinging();
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, 1000L);
    }

    /** Ferma il suono, rimette il volume e toglie la notifica. */
    private void quiet() {
        bell.stopped();
        main.removeCallbacks(timeout);
        drop();
        buzz(false);
        if (oldVolume >= 0) {
            AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            try {
                if (audio != null) {
                    audio.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0);
                }
            } catch (RuntimeException ignored) {
                // Non si può: resta com'è
            }
            oldVolume = -1;
        }
        NotificationManager manager = (NotificationManager)
            getSystemService(Context.NOTIFICATION_SERVICE);
        manager.cancel(RING_ID);
    }

    /**
     * Vibra insieme al suono, finché suona: in tasca o sul divano si sente anche quando non si
     * sente il suono. Come sveglia, perché vibri anche con il telefono in silenzioso.
     */
    @SuppressWarnings("deprecation")
    private void buzz(boolean on) {
        Vibrator vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        try {
            if (!on) {
                vibrator.cancel();
                return;
            }
            AudioAttributes alarm = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM).build();
            // Mezzo secondo sì e mezzo no, ripetuto dall'inizio finché non lo si ferma
            vibrator.vibrate(VibrationEffect.createWaveform(new long[] {0, 500, 500}, 0), alarm);
        } catch (RuntimeException e) {
            // Vibrazione rifiutata: resta il suono
            Log.w(TAG, "Vibrazione: " + e);
        }
    }

    /** Due note alterne, un secondo che si ripete: si sente da un'altra stanza. */
    private AudioTrack build() {
        short[] samples = new short[RATE];
        int half = RATE / 2;
        int fade = RATE / 200;
        for (int index = 0; index < samples.length; index++) {
            double hertz = 1400.0;
            int place = index;
            if (index >= half) {
                hertz = 1900.0;
                place = index - half;
            }
            double envelope = 1.0;
            if (place < fade) {
                envelope = (double) place / fade;
            } else if (half - place < fade) {
                envelope = (double) (half - place) / fade;
            }
            double value = Math.sin(2.0 * Math.PI * hertz * place / RATE) * envelope * 0.9;
            samples[index] = (short) (value * Short.MAX_VALUE);
        }
        AudioTrack created = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder()
                // Il flusso della sveglia: la suoneria in silenzioso non lo spegne
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            .setAudioFormat(new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build())
            .setBufferSizeInBytes(samples.length * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build();
        if (created.getState() == AudioTrack.STATE_UNINITIALIZED) {
            created.release();
            throw new UnsupportedOperationException("Traccia non inizializzata");
        }
        created.write(samples, 0, samples.length);
        created.setLoopPoints(0, samples.length, -1);
        return created;
    }

    private void drop() {
        if (siren != null) {
            try {
                siren.stop();
            } catch (RuntimeException ignored) {
                // Non suonava
            }
            try {
                siren.release();
            } catch (RuntimeException ignored) {
                // Già rilasciata
            }
            siren = null;
        }
    }

    /** Vero mentre suona: lo leggono le prove. */
    static boolean isRinging() {
        return running != null && running.bell.isRinging();
    }

    // ---------------------------------------------------------------- notifiche

    private Notification listening() {
        Context localized = Locales.wrap(this);
        NotificationManager manager = (NotificationManager)
            getSystemService(Context.NOTIFICATION_SERVICE);
        // Silenziosa e in fondo: dice solo che il servizio c'è, come vuole Android
        NotificationChannel channel = new NotificationChannel(CHANNEL_QUIET,
            localized.getString(R.string.findme_channel), NotificationManager.IMPORTANCE_MIN);
        channel.setDescription(localized.getString(R.string.findme_channel_text));
        manager.createNotificationChannel(channel);
        int count = load(this).keys().size();
        return new Notification.Builder(this, CHANNEL_QUIET)
            .setSmallIcon(R.drawable.ic_bluetooth)
            .setContentTitle(localized.getString(R.string.findme_listening, count))
            .setContentText(localized.getString(R.string.findme_listening_text))
            .setContentIntent(openApp(7))
            .setOngoing(true)
            .build();
    }

    private void notifyRinging() {
        Context localized = Locales.wrap(this);
        NotificationManager manager = (NotificationManager)
            getSystemService(Context.NOTIFICATION_SERVICE);
        // Importante: compare sopra le altre, e «Ferma» sta a un tocco
        NotificationChannel channel = new NotificationChannel(CHANNEL_RING,
            localized.getString(R.string.findme_ring_channel),
            NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(localized.getString(R.string.findme_ring_channel_text));
        // Il suono lo fa già il servizio
        channel.setSound(null, null);
        manager.createNotificationChannel(channel);
        String name = choices.nameOf(bell.ringer());
        if (name.isEmpty()) {
            name = Tethers.addressOf(bell.ringer());
        }
        Intent stop = new Intent(this, FindPhone.class);
        stop.setAction(ACTION_STOP);
        PendingIntent stopping = PendingIntent.getService(this, 8, stop,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = localized.getString(R.string.findme_ringing_text);
        Notification notice = new Notification.Builder(this, CHANNEL_RING)
            .setSmallIcon(R.drawable.ic_bluetooth)
            .setContentTitle(localized.getString(R.string.findme_ringing, name))
            .setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openApp(9))
            .setDeleteIntent(stopping)
            .addAction(new Notification.Action.Builder(null,
                localized.getString(R.string.findme_stop), stopping).build())
            .setOngoing(true)
            .build();
        manager.notify(RING_ID, notice);
    }

    private PendingIntent openApp(int code) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, code, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
