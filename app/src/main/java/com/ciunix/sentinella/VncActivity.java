package com.ciunix.sentinella;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Map;

/**
 * Lo schermo VNC di un computer della persona (`Vnc`). Si apre solo per un apparecchio segnato
 * «Lo conosco», e il collegamento parte solo se l'indirizzo è nella rete del telefono e ha
 * ancora il MAC di quell'apparecchio: fuori casa, a quell'indirizzo c'è quello di un altro.
 * La password resta in questa pagina e non si salva. Uscendo dalla pagina ci si scollega.
 */
public class VncActivity extends Activity {

    private static final String EXTRA_KEY = "key";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_IP = "ip";
    private static final String EXTRA_MAC = "mac";
    private static final String EXTRA_PORT = "port";
    private static final int CONNECT_MS = 3000;
    /** Tenuto fermo così a lungo, è il tasto destro. */
    private static final long LONG_MS = 600L;

    // Tasti X11 senza lettera
    private static final int KEY_ESCAPE = 0xFF1B;
    private static final int KEY_BACK = 0xFF08;
    private static final int KEY_ENTER = 0xFF0D;
    private static final int KEY_TAB = 0xFF09;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Ui ui;
    private String name = "";
    private String ip = "";
    private String mac = "";
    private int port = 5900;
    private EditText passField = null;
    private String password = "";
    /** Ogni collegamento ha il suo numero: le notizie di uno vecchio non contano. */
    private int session = 0;
    private Vnc vnc = null;
    private Screen screen = null;
    private EditText typing = null;
    /** Tocchi e tasti partono da qui: mai la rete sul thread grafico. */
    private HandlerThread sender = null;
    private Handler sending = null;

    /** Apre lo schermo di un apparecchio della persona; deviceKey è la chiave del censimento. */
    static void open(Context context, String deviceKey, String name,
                     NetworkScanner.Device device, int port) {
        Intent intent = new Intent(context, VncActivity.class);
        intent.putExtra(EXTRA_KEY, deviceKey);
        intent.putExtra(EXTRA_NAME, name);
        intent.putExtra(EXTRA_IP, device.ip);
        intent.putExtra(EXTRA_MAC, device.mac);
        intent.putExtra(EXTRA_PORT, port);
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        context.startActivity(intent);
    }

    private String s(int id, Object... args) {
        return getString(id, args);
    }

    private static String orEmpty(String text) {
        if (text == null) {
            return "";
        }
        return text;
    }

    // ---------------------------------------------------------------- ciclo di vita

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Locales.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ui = new Ui(this);
        String key = orEmpty(getIntent().getStringExtra(EXTRA_KEY));
        name = orEmpty(getIntent().getStringExtra(EXTRA_NAME));
        ip = orEmpty(getIntent().getStringExtra(EXTRA_IP));
        mac = orEmpty(getIntent().getStringExtra(EXTRA_MAC));
        port = getIntent().getIntExtra(EXTRA_PORT, port);
        setTitle(name);
        // La regola vale qui, non solo dove si disegna il pulsante
        Census.Known known = Inspector.census(this).knownFor(key);
        if (known == null || known.symbol.isCamera() || ip.isEmpty()) {
            finish();
            return;
        }
        showForm("");
    }

    @Override
    protected void onStop() {
        // Lo schermo di un altro computer non resta aperto in secondo piano
        hangUp();
        super.onStop();
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        showForm(s(R.string.vnc_closed));
    }

    @Override
    protected void onDestroy() {
        hangUp();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void hangUp() {
        session = session + 1;
        if (vnc != null) {
            final Vnc gone = vnc;
            vnc = null;
            // Chiudere un collegamento può aspettare la rete: non sul thread grafico
            new Thread(new Runnable() {
                @Override
                public void run() {
                    gone.close();
                }
            }, "sentinella-vnc-chiudi").start();
        }
        if (sender != null) {
            sender.quitSafely();
            sender = null;
            sending = null;
        }
    }

    // ---------------------------------------------------------------- entrata

    private void showForm(String problem) {
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(24));
        content.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        content.addView(ui.label(name, 22, Ui.TEXT, true));
        content.addView(ui.mono(Services.address(ip, port), 14, Ui.SOFT), ui.below(4));
        if (!problem.isEmpty()) {
            content.addView(ui.label(problem, 16, Ui.ALERT, true), ui.below(16));
        }
        content.addView(ui.label(s(R.string.vnc_note), 14, Ui.SOFT, false), ui.below(16));
        content.addView(ui.label(s(R.string.vnc_password), 15, Ui.TEXT, true), ui.below(16));
        passField = new EditText(this);
        passField.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passField.setText(password);
        passField.setContentDescription(s(R.string.vnc_password));
        content.addView(passField, ui.below(4));
        content.addView(ui.primary(R.drawable.ic_computer, s(R.string.vnc_connect),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    password = passField.getText().toString();
                    connect();
                }
            }), ui.below(16));
        content.addView(ui.secondary(R.drawable.ic_close, s(R.string.vnc_leave),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    finish();
                }
            }), ui.below(8));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.PAGE);
        scroll.addView(content);
        setContentView(scroll);
    }

    private void showWaiting() {
        LinearLayout content = ui.column();
        content.setPadding(ui.dp(16), ui.dp(24), ui.dp(16), ui.dp(24));
        content.setBackgroundColor(Ui.PAGE);
        content.addView(ui.label(s(R.string.vnc_connecting, Services.address(ip, port)), 16,
            Ui.TEXT, false));
        setContentView(content);
    }

    /** Un tocco, un tentativo: se non entra si dice perché e si torna alla password. */
    private void connect() {
        hangUp();
        final int mine = session;
        final String typed = password;
        showWaiting();
        sender = new HandlerThread("sentinella-vnc-tasti");
        sender.start();
        sending = new Handler(sender.getLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                String problem = "";
                try {
                    Socket socket = reach();
                    if (socket == null) {
                        problem = s(R.string.vnc_not_here);
                    } else {
                        final Vnc client = new Vnc(socket, typed, new Watcher(mine));
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                if (mine == session) {
                                    vnc = client;
                                } else {
                                    client.close();
                                }
                            }
                        });
                        client.run();
                        problem = s(R.string.vnc_closed);
                    }
                } catch (Vnc.Failure failure) {
                    problem = why(failure);
                } catch (IOException error) {
                    problem = s(R.string.vnc_silent);
                } catch (RuntimeException error) {
                    problem = s(R.string.vnc_broken);
                }
                final String said = problem;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (mine == session) {
                            vnc = null;
                            showForm(said);
                        }
                    }
                });
            }
        }, "sentinella-vnc").start();
    }

    /** Il collegamento, solo dal Wi-Fi e solo verso l'apparecchio giusto; null se non si può. */
    private Socket reach() throws IOException {
        Link link = Inspector.wifiLink(this);
        if (link == null) {
            return null;
        }
        InetAddress there = link.resolve(ip);
        if (!link.isNear(there)) {
            return null;
        }
        Socket socket = link.tcp(there, port, CONNECT_MS);
        // Il router può aver dato l'indirizzo a un altro: il tocco era per il suo
        Map<String, String> around = NetworkScanner.neighbours();
        String now = around.get(ip);
        if (now != null && RadioRules.isMac(mac) && !now.equalsIgnoreCase(mac)) {
            socket.close();
            return null;
        }
        return socket;
    }

    private String why(Vnc.Failure failure) {
        String reason = "";
        if (!failure.reason.isEmpty()) {
            reason = " (" + failure.reason + ")";
        }
        if (failure.why == Vnc.Why.NOT_VNC) {
            return s(R.string.vnc_not_vnc);
        }
        if (failure.why == Vnc.Why.PASSWORD_NEEDED) {
            return s(R.string.vnc_password_needed);
        }
        if (failure.why == Vnc.Why.REFUSED) {
            return s(R.string.vnc_refused) + reason;
        }
        if (failure.why == Vnc.Why.NO_METHOD) {
            return s(R.string.vnc_no_method);
        }
        if (failure.why == Vnc.Why.TOO_BIG) {
            return s(R.string.vnc_too_big) + reason;
        }
        return s(R.string.vnc_broken);
    }

    /** Le notizie del collegamento, dal thread che legge. */
    private class Watcher implements Vnc.Listener {
        private final int mine;

        Watcher(int mine) {
            this.mine = mine;
        }

        @Override
        public void ready(final String desktop, int width, int height) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (mine == session) {
                        showScreen(desktop);
                    }
                }
            });
        }

        @Override
        public void frame() {
            Screen shown = screen;
            if (shown != null) {
                shown.postInvalidate();
            }
        }
    }

    // ---------------------------------------------------------------- schermo

    private void showScreen(String desktop) {
        LinearLayout page = ui.column();
        page.setBackgroundColor(0xFF000000);
        screen = new Screen(this);
        screen.setContentDescription(s(R.string.vnc_screen, desktop));
        page.addView(screen, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f));
        LinearLayout bar = ui.column();
        bar.setBackgroundColor(Ui.PAGE);
        bar.setPadding(ui.dp(8), ui.dp(6), ui.dp(8), ui.dp(6));
        bar.addView(ui.label(s(R.string.vnc_help), 13, Ui.SOFT, false));
        LinearLayout write = ui.line();
        typing = new EditText(this);
        typing.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        typing.setHint(s(R.string.vnc_type_hint));
        write.addView(typing, ui.rest(0));
        write.addView(ui.secondary(R.drawable.ic_edit, s(R.string.vnc_type),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    final String text = typing.getText().toString();
                    typing.setText("");
                    send(new Step() {
                        @Override
                        void with(Vnc client) throws IOException {
                            client.type(text);
                        }
                    });
                }
            }), ui.beside(6));
        bar.addView(write, ui.below(4));
        LinearLayout keys = ui.line();
        addKey(keys, "Esc", KEY_ESCAPE);
        addKey(keys, "Tab", KEY_TAB);
        addKey(keys, "⌫", KEY_BACK);
        addKey(keys, s(R.string.vnc_enter), KEY_ENTER);
        bar.addView(keys, ui.below(4));
        bar.addView(ui.secondary(R.drawable.ic_close, s(R.string.vnc_leave),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    finish();
                }
            }), ui.below(4));
        page.addView(bar);
        setContentView(page);
    }

    private void addKey(LinearLayout keys, String label, final int keysym) {
        View button = ui.secondary(0, label, new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                send(new Step() {
                    @Override
                    void with(Vnc client) throws IOException {
                        client.tap(keysym);
                    }
                });
            }
        });
        int gap = 6;
        if (keys.getChildCount() == 0) {
            gap = 0;
        }
        keys.addView(button, ui.rest(gap));
    }

    /** Qualcosa da mandare al computer. */
    private abstract static class Step {
        abstract void with(Vnc client) throws IOException;
    }

    /** In fila sul thread dei tasti; se il collegamento è caduto se ne accorge chi legge. */
    private void send(final Step step) {
        final Vnc client = vnc;
        Handler queue = sending;
        if (client == null || queue == null) {
            return;
        }
        queue.post(new Runnable() {
            @Override
            public void run() {
                try {
                    step.with(client);
                } catch (IOException ignored) {
                    // Il collegamento è chiuso: lo dirà il thread che legge
                }
            }
        });
    }

    /** Lo schermo, rimpicciolito per starci tutto; i tocchi diventano il puntatore. */
    private class Screen extends View {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect from = new Rect();
        private final Rect to = new Rect();
        private final int slop;
        private Bitmap bitmap = null;
        private float downX = 0;
        private float downY = 0;
        private long downAt = 0;
        private boolean dragging = false;

        Screen(Context context) {
            super(context);
            slop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Vnc client = vnc;
            if (client == null) {
                return;
            }
            synchronized (client.lock) {
                if (client.width <= 0 || client.height <= 0) {
                    return;
                }
                if (bitmap == null || bitmap.getWidth() != client.width
                        || bitmap.getHeight() != client.height) {
                    bitmap = Bitmap.createBitmap(client.width, client.height,
                        Bitmap.Config.ARGB_8888);
                }
                bitmap.setPixels(client.pixels, 0, client.width, 0, 0, client.width,
                    client.height);
            }
            place(bitmap.getWidth(), bitmap.getHeight());
            canvas.drawBitmap(bitmap, from, to, paint);
        }

        /** Il rettangolo in cui sta lo schermo, centrato e senza deformarlo. */
        private void place(int wide, int high) {
            from.set(0, 0, wide, high);
            float scale = Math.min(getWidth() / (float) wide, getHeight() / (float) high);
            int w = Math.round(wide * scale);
            int h = Math.round(high * scale);
            int left = (getWidth() - w) / 2;
            int top = (getHeight() - h) / 2;
            to.set(left, top, left + w, top + h);
        }

        private int screenX(float x) {
            if (to.width() <= 0) {
                return 0;
            }
            return Math.round((x - to.left) * from.width() / (float) to.width());
        }

        private int screenY(float y) {
            if (to.height() <= 0) {
                return 0;
            }
            return Math.round((y - to.top) * from.height() / (float) to.height());
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            final int x = screenX(event.getX());
            final int y = screenY(event.getY());
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                downAt = event.getEventTime();
                dragging = false;
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (!dragging && (Math.abs(event.getX() - downX) > slop
                        || Math.abs(event.getY() - downY) > slop)) {
                    dragging = true;
                }
                if (dragging) {
                    point(x, y, 1);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                if (dragging) {
                    point(x, y, 0);
                } else {
                    int button = 1;
                    if (event.getEventTime() - downAt >= LONG_MS) {
                        button = 4;
                    }
                    point(x, y, button);
                    point(x, y, 0);
                }
                performClick();
                return true;
            }
            return true;
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }

        private void point(final int x, final int y, final int buttons) {
            send(new Step() {
                @Override
                void with(Vnc client) throws IOException {
                    client.pointer(x, y, buttons);
                }
            });
        }
    }
}
