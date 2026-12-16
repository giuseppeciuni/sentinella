package com.ciunix.sentinella;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Looper;
import android.view.Surface;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.MediaCodecInfoBuilder;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowAudioTrack;
import org.robolectric.shadows.ShadowMediaCodec;
import org.robolectric.shadows.ShadowMediaCodecList;
import org.robolectric.shadows.ShadowSystemClock;

/** Pilota CameraPlayer con un Rtsp finto e un decodificatore finto che si rompe a comando. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LettoreVideo {
    static final byte KEY = 1, DELTA = 2, POISON = 9;
    final List<String> events = Collections.synchronizedList(new ArrayList<String>());
    final List<Session> sessions = Collections.synchronizedList(new ArrayList<Session>());
    /** Primo byte di ogni fotogramma arrivato a un decodificatore; "|" a ogni decodificatore nuovo. */
    final StringBuffer fed = new StringBuffer();
    final StringBuffer names = new StringBuffer();
    volatile CountDownLatch jam = null;
    volatile boolean alwaysBroken = false;
    volatile boolean noWifi = false;
    Surface surface;
    Tested player;

    /** Un collegamento: play() resta aperto finché il test non lo fa cadere o non lo ferma. */
    class Session extends Rtsp {
        volatile Listener out; volatile Failure end; volatile boolean closed;
        final CountDownLatch open = new CountDownLatch(1), over = new CountDownLatch(1);
        Session() { super(null, null, Login.NONE); }
        @Override void play(Listener listener) throws Failure {
            out = listener; open.countDown();
            try { over.await(); } catch (InterruptedException e) { throw new RuntimeException(e); }
            if (end != null) throw end;
        }
        @Override void stop() { closed = true; over.countDown(); }
        void drop(Rtsp.Problem p, String d) { end = new Failure(p, d); over.countDown(); }
        void format() { out.onVideoFormat(new Video("H.264", "video/avc", new int[] {1920, 1080, 1, 1},
            new byte[][] {{0, 0, 0, 1, 0x67}, {0, 0, 0, 1, 0x68}})); }
        void frame(byte kind, long ms) { out.onVideo(new byte[] {kind, 0, 0}, ms * 1000, kind != DELTA); }
    }

    static class NoLink implements Link {
        public InetAddress resolve(String h) { return null; }
        public Socket tcp(InetAddress a, int p, int t) { return null; }
        public DatagramSocket udp() { return null; }
        public HttpURLConnection http(URL u) { return null; }
    }

    class Tested extends CameraPlayer {
        Tested() { super(RuntimeEnvironment.getApplication(), null, Login.NONE, new Watcher() {
            public void onConnecting(boolean again) { events.add("connecting:" + again); }
            public void onLive() { events.add("live"); }
            public void onFrozen() { events.add("frozen"); }
            public void onSize(int w, int h) { events.add("size:" + w + "x" + h); }
            public void onAudio(boolean a) { events.add("audio:" + a); }
            public void onMuted() { events.add("muted"); }
            public void onFailed(Rtsp.Problem p, String d) { events.add("failed:" + p + ":" + d); }
        }); }
        @Override Link link() { return noWifi ? null : new NoLink(); }
        @Override Rtsp open(Link link) { Session s = new Session(); sessions.add(s); return s; }
    }

    ShadowMediaCodec.CodecConfig codec(final String name, final boolean broken) {
        return new ShadowMediaCodec.CodecConfig(64 * 1024, 64 * 1024, new ShadowMediaCodec.CodecConfig.Codec() {
            public void onConfigured(MediaFormat f, Surface s, android.media.MediaCrypto c, int flags) {
                fed.append('|'); names.append(name).append(' ');
                assertTrue(f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) >= 1920 * 1080 * 3 / 4);
                assertNotNull(f.getByteBuffer("csd-0")); assertNotNull(f.getByteBuffer("csd-1"));
            }
            public void process(ByteBuffer in, ByteBuffer out) {
                CountDownLatch wait = jam;
                if (wait != null) { try { wait.await(20, TimeUnit.SECONDS); } catch (InterruptedException e) { } }
                byte kind = in.get(in.position()); fed.append(kind);
                if (kind == POISON || broken || alwaysBroken) throw new IllegalStateException("codec rotto");
                out.put(in);
            }
        });
    }

    @Before public void up() {
        ShadowMediaCodec.addDecoder("video/avc", codec("predefinito", false));
        surface = new Surface(new SurfaceTexture(0));
        player = new Tested();
    }
    @After public void down() { if (jam != null) jam.countDown(); player.stop(); }

    void idle() { Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    void until(String what, Callable<Boolean> ok) throws Exception {
        long end = System.nanoTime() + 5000000000L;
        while (true) {
            idle();
            if (ok.call()) return;
            if (System.nanoTime() > end) fail("non successo: " + what + " — eventi " + events + " dati " + fed + " decodificatori " + names);
            Thread.sleep(5);
        }
    }
    void expect(final String event, final int times) throws Exception {
        until(event + " x" + times, () -> Collections.frequency(events, event) >= times);
        assertEquals(event, times, Collections.frequency(events, event));
    }
    Session session(final int number) throws Exception {
        until("collegamento " + number, () -> sessions.size() >= number);
        Session s = sessions.get(number - 1); assertTrue(s.open.await(5, TimeUnit.SECONDS)); return s;
    }
    void feeds(final String expected) throws Exception { until("dati " + expected, () -> fed.toString().equals(expected)); }
    void advance(long ms) { ShadowSystemClock.advanceBy(Duration.ofMillis(ms)); }
    Session live() throws Exception {
        player.start(surface);
        Session s = session(1); s.format(); s.frame(KEY, 0);
        expect("live", 1);
        return s;
    }

    @Test public void direttaBloccoERipresa() throws Exception {
        Session s = live();
        assertEquals(Arrays.asList("connecting:false", "size:1920x1080", "audio:false", "live"), events);
        advance(2900); Thread.sleep(250); idle();
        assertFalse("troppo presto", events.contains("frozen"));
        advance(200); expect("frozen", 1);
        s.frame(DELTA, 3100); expect("live", 2);
        // Numeri per la grafica tecnica: 10 fotogrammi in 2 secondi
        for (int i = 0; i < 10; i++) s.frame(DELTA, 3200 + i * 40);
        feeds("|122222222222"); advance(2000);
        until("numeri", () -> player.summary().contains("fps"));
        assertTrue(player.summary(), player.summary().startsWith("H.264 · 1920×1080 · "));
        System.out.println("summary: " + player.summary());
    }

    @Test public void decodificatoreRottoRiparteDalFotogrammaChiave() throws Exception {
        Session s = live();
        s.frame(POISON, 40); feeds("|19");
        until("errore assorbito", () -> { s.frame(DELTA, 80); Thread.sleep(20); return true; });
        s.frame(DELTA, 120); s.frame(DELTA, 160); s.frame(KEY, 200); s.frame(DELTA, 240);
        // Il nuovo decodificatore comincia da un fotogramma chiave, mai da uno parziale
        feeds("|19|12");
        assertFalse(events.toString(), events.toString().contains("failed"));
    }

    @Test public void treErroriSenzaImmagine() throws Exception {
        alwaysBroken = true;
        player.start(surface); Session s = session(1); s.format();
        for (int i = 0; i < 3; i++) { final int n = i + 1; s.frame(KEY, i * 1000); until("errore " + n, () -> fed.toString().replace("|", "").length() == n); Thread.sleep(50); }
        expect("failed:UNSUPPORTED:H.264 1920×1080", 1);
        assertTrue("rete chiusa", s.closed); assertFalse(events.contains("live"));
        assertEquals(1, sessions.size());
    }

    @Test public void dopoUnDecodificatoreRottoNeProvaUnAltro() throws Exception {
        for (String name : new String[] {"hw.avc", "sw.avc"}) {
            ShadowMediaCodecList.addCodec(MediaCodecInfoBuilder.newBuilder().setName(name).setCapabilities(
                MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder().setMediaFormat(
                    MediaFormat.createVideoFormat("video/avc", 1920, 1080)).setColorFormats(new int[] {1})
                    .setProfileLevels(new MediaCodecInfo.CodecProfileLevel[0]).build()).build());
            ShadowMediaCodec.addDecoder(name, codec(name, name.startsWith("hw")));
        }
        player.start(surface); Session s = session(1); s.format();
        s.frame(KEY, 0); feeds("|1"); Thread.sleep(50);
        s.frame(KEY, 1000); expect("live", 1);
        assertEquals("hw.avc sw.avc ", names.toString());
    }

    @Test public void siRicollegaESiFermaSulleCredenziali() throws Exception {
        Session first = live();
        first.drop(Rtsp.Problem.LOST, ""); expect("connecting:true", 1);
        Thread.sleep(150); assertEquals("prima aspetta", 1, sessions.size());
        advance(1000); Session second = session(2); second.format(); second.frame(KEY, 0); expect("live", 2);
        // Ciò che arriva in ritardo dal collegamento vecchio non conta
        int before = fed.length(); first.frame(KEY, 0); Thread.sleep(150); assertEquals(before, fed.length());
        second.drop(Rtsp.Problem.PASSWORD_WRONG, "401"); expect("failed:PASSWORD_WRONG:401", 1);
        advance(60000); Thread.sleep(200); idle();
        assertEquals("nessun secondo tentativo", 2, sessions.size());
        assertEquals("failed è l'ultimo", "failed:PASSWORD_WRONG:401", events.get(events.size() - 1));
    }

    /** Le attese vere sommano 45 s: qui si accorciano, il numero dei tentativi resta quello. */
    @Test public void siArrendeDopoSeiTentativi() throws Exception {
        java.lang.reflect.Field field = CameraPlayer.class.getDeclaredField("RETRY_MS"); field.setAccessible(true);
        long[] waits = (long[]) field.get(null); long[] real = waits.clone(); Arrays.fill(waits, 20L);
        try {
            live().drop(Rtsp.Problem.LOST, "");
            for (int n = 2; n <= 1 + real.length; n++) {
                final int wanted = n;
                // L'orologio simulato sta fermo: lo porto avanti finché l'attesa finisce
                until("tentativo " + n, () -> { advance(25); return sessions.size() >= wanted; });
                session(n).drop(Rtsp.Problem.REFUSED, "");
            }
            expect("failed:REFUSED:", 1);
            Thread.sleep(300); idle();
            assertEquals("sei tentativi e basta", 7, sessions.size());
            assertEquals("un solo avviso", 1, Collections.frequency(events, "connecting:true"));
        } finally { System.arraycopy(real, 0, waits, 0, real.length); }
    }

    @Test public void primoCollegamentoFallitoNonRiprova() throws Exception {
        player.start(surface); session(1).drop(Rtsp.Problem.SILENT, "");
        expect("failed:SILENT:", 1); advance(60000); Thread.sleep(150); assertEquals(1, sessions.size());
        noWifi = true; events.clear(); player = new Tested(); player.start(surface);
        expect("failed:NO_WIFI:", 1);
    }

    @Test public void telefonoLentoSaltaInAvanti() throws Exception {
        Session s = live();
        jam = new CountDownLatch(1); s.frame(DELTA, 40); Thread.sleep(50);
        for (int i = 2; i < 70; i++) s.frame(DELTA, i * 40);   // 2,7 s di arretrato
        s.frame(KEY, 2800); s.frame(DELTA, 2840);
        CountDownLatch free = jam; jam = null; free.countDown();
        feeds("|1212");
    }

    @Test public void stopRapidoESilenzioso() throws Exception {
        final Session s = live();
        s.frame(DELTA, 40); s.out.onVideoFormat(new Rtsp.Video("H.264", "video/avc", new int[] {640, 360, 1, 1}, new byte[][] {{1}, {2}}));
        Thread.sleep(100);   // onSize(640x360) è già in coda ma non consegnato
        int before = events.size(); long t = System.nanoTime(); player.stop(); long ms = (System.nanoTime() - t) / 1000000;
        System.out.println("stop: " + ms + " ms"); assertTrue("stop lento: " + ms, ms < 500);
        assertTrue(s.closed); s.frame(KEY, 100); s.drop(Rtsp.Problem.LOST, ""); Thread.sleep(200); idle();
        assertEquals("callback dopo stop: " + events, before, events.size());
        player.stop(); player.setMuted(false); player.start(surface); idle(); assertEquals(1, sessions.size());
        for (Thread thread : Thread.getAllStackTraces().keySet()) assertFalse(thread.getName(), thread.getName().equals("sentinella-video") && thread.isAlive());
    }

    @Test public void audioMutoPoiAccesoPoiPerso() throws Exception {
        final java.io.ByteArrayOutputStream heard = new java.io.ByteArrayOutputStream();
        ShadowAudioTrack.addAudioDataListener((track, data, format) -> { synchronized (heard) { heard.write(data, 0, data.length); } });
        AudioManager manager = (AudioManager) RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE);
        ShadowAudioManager shadow = Shadows.shadowOf(manager);
        player.start(surface); Session s = session(1); s.format();
        s.out.onAudioFormat(new Rtsp.Audio("G.711", "", 8000, 1, new byte[0]));
        s.frame(KEY, 0); expect("live", 1); expect("audio:true", 1); assertFalse(events.contains("audio:false"));
        s.out.onAudio(new byte[] {7, 7}, 0); Thread.sleep(100);
        assertEquals("da muto non si suona", 0, heard.size()); assertNull(shadow.getLastAudioFocusRequest());
        player.setMuted(false);
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, shadow.getLastAudioFocusRequest().durationHint);
        s.out.onAudio(new byte[] {1, 2, 3, 4}, 20000); until("suono", () -> heard.size() == 4);
        // Una telefonata: si torna muti da soli, e il focus viene restituito
        shadow.getLastAudioFocusRequest().listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        expect("muted", 1); assertNotNull(shadow.getLastAbandonedAudioFocusRequest());
        s.out.onAudio(new byte[] {5, 6}, 40000); Thread.sleep(150); assertEquals(4, heard.size());
        // Focus negato: resta muto e lo dice
        shadow.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED); player.setMuted(false); expect("muted", 2);
    }
}
