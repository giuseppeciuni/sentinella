package com.ciunix.sentinella;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Process;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.HttpAuthHandler;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ServiceWorkerController;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mostra dentro l'app la pagina web di un dispositivo della rete locale: di solito è quella con
 * cui si comanda una telecamera, un router o una stampante.
 * L'apparecchio può essere proprio quello sospetto, quindi la pagina sta in un recinto: vive in
 * un processo a parte (vedi il manifest), non riceve permessi, parla solo con l'apparecchio da
 * cui arriva, non sa che telefono è e quando si chiude non lascia traccia.
 * Sentinella non prova mai ad accedere: nome utente e password li scrive solo l'utente.
 */
public class AdminActivity extends Activity {

    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_IP = "ip";
    private static final String EXTRA_URL = "url";
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    /** Tempo lasciato a WebView per cancellare i dati prima di chiudere il processo. */
    private static final long CLEANUP_MS = 1500L;

    /** Schermate vive in questo processo: finché ce n'è una il processo non va chiuso. */
    private static int alive = 0;

    /** Nomi già controllati: vero se portano all'apparecchio. La usano più thread. */
    private final Map<String, Boolean> hosts = new ConcurrentHashMap<String, Boolean>();
    /** Richieste di password arrivate insieme: risponde a tutte una sola finestra. */
    private final List<HttpAuthHandler> waiting = new ArrayList<HttpAuthHandler>();
    private Ui ui;
    private String ip = "";
    private String url = "";
    private FrameLayout stage;
    private ProgressBar progress;
    private WebView web = null;
    private View panel = null;
    private AlertDialog dialog = null;
    /** Vero se nella WebView c'è una pagina, e non il vuoto o un errore. */
    private boolean shown = false;
    /** Vero se l'ultima pagina chiesta è comparsa. Cambia anche fuori dal thread grafico. */
    private volatile boolean arrived = false;

    private final View.OnClickListener reloadListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            reload();
        }
    };

    private final View.OnClickListener browserListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            openBrowser();
        }
    };

    private final View.OnClickListener closeListener = new View.OnClickListener() {
        @Override
        public void onClick(View view) {
            finish();
        }
    };

    /** Apre la pagina di un dispositivo. L'indirizzo deve stare sul dispositivo stesso. */
    static void open(Context context, String name, String ip, String url) {
        Intent intent = new Intent(context, AdminActivity.class);
        intent.putExtra(EXTRA_NAME, name);
        intent.putExtra(EXTRA_IP, ip);
        intent.putExtra(EXTRA_URL, url);
        // Due tocchi veloci sul pulsante non devono aprirla due volte
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        context.startActivity(intent);
    }

    // ---------------------------------------------------------------- ciclo di vita

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Locales.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        alive = alive + 1;
        ui = new Ui(this);
        ip = getIntent().getStringExtra(EXTRA_IP);
        url = getIntent().getStringExtra(EXTRA_URL);
        String name = getIntent().getStringExtra(EXTRA_NAME);
        setTitle(name);
        setContentView(buildScreen(name));
        reload();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (web != null) {
            web.onResume();
        }
    }

    @Override
    protected void onStop() {
        // Una telecamera può trasmettere anche l'audio: in secondo piano deve tacere
        if (web != null) {
            web.onPause();
        }
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.clearHistory();
            web.clearCache(true);
            web.clearSslPreferences();
            dropWeb();
        }
        alive = alive - 1;
        // WebView ricorda le password HTTP finché vive il processo, e non offre un modo per
        // cancellarle: qui non gira altro, quindi finita la pagina il processo si può chiudere
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                if (alive == 0) {
                    Process.killProcess(Process.myPid());
                }
            }
        }, CLEANUP_MS);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- schermata

    private View buildScreen(String name) {
        LinearLayout bar = ui.line();
        bar.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        bar.addView(ui.iconButton(R.drawable.ic_back, getString(R.string.action_back), Ui.TEXT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    onBackPressed();
                }
            }));
        LinearLayout titles = ui.column();
        titles.addView(ui.lines(ui.label(name, 17, Ui.TEXT, true), 1));
        titles.addView(ui.lines(ui.mono(url, 13, Ui.SOFT), 1));
        bar.addView(titles, ui.rest(4));
        bar.addView(ui.iconButton(R.drawable.ic_refresh, getString(R.string.admin_reload), Ui.BRAND,
            reloadListener));
        bar.addView(ui.iconButton(R.drawable.ic_external, getString(R.string.admin_open_browser),
            Ui.BRAND,
            browserListener));

        LinearLayout notice = ui.line();
        notice.setBackgroundColor(Ui.BRAND_TINT);
        notice.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        notice.addView(ui.icon(R.drawable.ic_info, Ui.BRAND, 22));
        notice.addView(ui.label(getString(R.string.admin_notice), 14, Ui.TEXT,
            false), ui.rest(12));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.BRAND));
        progress.setVisibility(View.INVISIBLE);
        stage = new FrameLayout(this);

        LinearLayout screen = ui.column();
        screen.addView(bar, ui.below(0));
        screen.addView(notice, ui.below(0));
        screen.addView(progress, new LinearLayout.LayoutParams(MATCH, ui.dp(4)));
        screen.addView(stage, new LinearLayout.LayoutParams(MATCH, 0, 1.0f));
        return screen;
    }

    /** Copre la pagina con una spiegazione e un pulsante: più chiaro dell'errore del browser. */
    private void showPanel(int drawable, String title, String text, LinearLayout button) {
        hidePanel();
        LinearLayout box = ui.column();
        box.setGravity(Gravity.CENTER);
        box.setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(24));
        box.addView(ui.badge(drawable, Ui.NEUTRAL, Ui.NEUTRAL_TINT, 96, ""));
        TextView heading = ui.label(title, 22, Ui.TEXT, true);
        heading.setGravity(Gravity.CENTER);
        heading.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(heading, ui.below(20));
        TextView body = ui.label(text, 17, Ui.SOFT, false);
        body.setGravity(Gravity.CENTER);
        box.addView(body, ui.below(8));
        box.addView(button, ui.below(24));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.PAGE);
        scroll.addView(box, new FrameLayout.LayoutParams(MATCH, WRAP));
        panel = scroll;
        stage.addView(panel, new FrameLayout.LayoutParams(MATCH, MATCH));
        if (web != null) {
            // Chi ascolta lo schermo non deve sentire la pagina che sta sotto
            web.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    private void hidePanel() {
        if (panel != null) {
            stage.removeView(panel);
            panel = null;
        }
        if (web != null) {
            web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        }
    }

    private LinearLayout retryButton() {
        return ui.primary(R.drawable.ic_refresh, getString(R.string.action_retry), reloadListener);
    }

    private LinearLayout closeButton() {
        return ui.primary(R.drawable.ic_close, getString(R.string.action_close), closeListener);
    }

    private void openBrowser() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException error) {
            toast(getString(R.string.admin_no_browser));
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- pagina

    /** Carica la pagina: la prima volta, a ogni nuovo tentativo e quando la si ricarica. */
    private void reload() {
        // Il Wi-Fi può essere caduto o cambiato: il vincolo va rifatto ogni volta
        if (!Inspector.bindToWifi(this)) {
            showPanel(R.drawable.ic_wifi, getString(R.string.admin_no_wifi_title),
                getString(R.string.admin_no_wifi_text),
                closeButton());
            return;
        }
        if (web == null && !createWeb()) {
            showPanel(R.drawable.ic_external, getString(R.string.admin_no_webview_title),
                getString(R.string.admin_no_webview_text),
                ui.primary(R.drawable.ic_external, getString(R.string.admin_open_browser),
                browserListener));
            return;
        }
        // Un nome che prima non si trovava adesso può portare all'apparecchio
        hosts.clear();
        arrived = false;
        String last = web.getUrl();
        if (shown) {
            web.reload();
        } else if (last != null && last.startsWith("http")) {
            // Dopo un errore riprovo proprio l'indirizzo che non ha risposto
            web.loadUrl(last);
        } else {
            web.loadUrl(url);
        }
    }

    /** Prepara la WebView. Falso se sul telefono manca o non è pronta. */
    private boolean createWeb() {
        try {
            web = new WebView(this);
            // Resti di una volta finita male: il processo può essere stato chiuso di colpo
            web.clearCache(true);
            forgetSite();
        } catch (RuntimeException error) {
            web = null;
            return false;
        }
        blockServiceWorkers();
        WebSettings settings = web.getSettings();
        // Senza JavaScript e archivio locale le pagine delle telecamere non funzionano
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        // Niente cache: ciò che WebView scrive comunque si cancella all'uscita
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        // Sono pagine da computer: si vedono intere e si ingrandiscono con due dita
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUserAgentString(anonymous(settings.getUserAgentString()));
        // Ciò che si scrive nella pagina non passa al gestore di password del telefono
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        web.setWebViewClient(new Fence());
        web.setWebChromeClient(new Chrome());
        stage.addView(web, 0, new FrameLayout.LayoutParams(MATCH, MATCH));
        return true;
    }

    /** Le richieste di un service worker non passano dal recinto: gli tolgo la rete. */
    private static void blockServiceWorkers() {
        try {
            ServiceWorkerController.getInstance().getServiceWorkerWebSettings()
                .setBlockNetworkLoads(true);
        } catch (RuntimeException ignored) {
            // Non gestiti da questa versione: la pagina si può aprire lo stesso
        }
    }

    /**
     * Nome del browser senza il modello del telefono: a un apparecchio sospetto non serve
     * saperlo. Resta la versione di Chrome, che alcune pagine controllano.
     */
    static String anonymous(String userAgent) {
        // Anche il modello può contenere delle parentesi, per esempio "moto g(7)"
        return userAgent.replaceFirst("\\((?:[^()]|\\([^()]*\\))*\\)", "(Linux; Android 10; K)")
            .replace("Version/4.0 ", "");
    }

    /** Butta la WebView con ciò che la pagina ha lasciato sul telefono. */
    private void dropWeb() {
        if (dialog != null) {
            dialog.dismiss();
        }
        waiting.clear();
        stage.removeView(web);
        web.destroy();
        web = null;
        shown = false;
        forgetSite();
    }

    private static void forgetSite() {
        WebStorage.getInstance().deleteAllData();
        CookieManager cookies = CookieManager.getInstance();
        cookies.removeAllCookies(null);
        // Senza questo la cancellazione resta in memoria e il file su disco no
        cookies.flush();
    }

    // ---------------------------------------------------------------- che cosa è permesso

    private static String hostOf(Uri uri) {
        String host = uri.getHost();
        if (host == null) {
            return "";
        }
        return host.toLowerCase(Locale.ROOT);
    }

    /** Vero o falso se si sa già dove porta un indirizzo, null se va chiesto al DNS. */
    private Boolean lookUp(Uri uri) {
        String scheme = String.valueOf(uri.getScheme()).toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return false;
        }
        String host = hostOf(uri);
        if (host.equals(ip)) {
            return true;
        }
        return hosts.get(host);
    }

    private boolean isOwn(Uri uri) {
        return Boolean.TRUE.equals(lookUp(uri));
    }

    /**
     * Chiede al DNS se un nome ("fritz.box") porta all'apparecchio. Può metterci secondi: mai
     * sul thread grafico. Ricordo anche i no, perché una pagina ripete spesso la stessa richiesta.
     */
    private boolean resolve(String host) {
        boolean own = false;
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                own = own || address.getHostAddress().equals(ip);
            }
        } catch (IOException ignored) {
            // Nome sconosciuto: di certo non è l'apparecchio
        }
        hosts.put(host, own);
        return own;
    }

    /** Collegamento verso un nome mai visto: lo controllo da parte, poi lo apro o avviso. */
    private void follow(final Uri uri) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean own = resolve(hostOf(uri));
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!own) {
                            refuse();
                        } else if (web != null) {
                            web.loadUrl(uri.toString());
                        }
                    }
                });
            }
        }, "sentinella-dns").start();
    }

    private void refuse() {
        if (isFinishing()) {
            return;
        }
        toast(getString(R.string.admin_external_blocked));
        if (!shown) {
            // Dietro non c'è ancora nessuna pagina: resterebbe uno schermo vuoto
            showPanel(R.drawable.ic_block, getString(R.string.admin_elsewhere_title),
                getString(R.string.admin_elsewhere_text), closeButton());
        }
    }

    // ---------------------------------------------------------------- domande all'utente

    /** Domanda con due risposte. Uscire con Indietro vale come Annulla. */
    private void ask(String title, String text, View content, String action,
                     final Runnable accepted, final Runnable refused) {
        if (isFinishing()) {
            refused.run();
            return;
        }
        dialog = new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(text)
            .setView(content)
            .setPositiveButton(action, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface box, int which) {
                    accepted.run();
                }
            })
            .setNegativeButton(getString(R.string.action_cancel),
            new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface box, int which) {
                    box.cancel();
                }
            })
            .setOnCancelListener(new DialogInterface.OnCancelListener() {
                @Override
                public void onCancel(DialogInterface box) {
                    refused.run();
                    // Se dietro non c'è nessuna pagina non resta nulla da guardare
                    if (!shown) {
                        finish();
                    }
                }
            })
            .show();
        // Un tocco fuori, per sbaglio, non deve valere come risposta
        dialog.setCanceledOnTouchOutside(false);
    }

    private void askCertificate(final SslErrorHandler handler) {
        ask(getString(R.string.admin_certificate_title),
            getString(R.string.admin_certificate_text), null, getString(R.string.action_proceed),
            new Runnable() {
                @Override
                public void run() {
                    handler.proceed();
                }
            }, new Runnable() {
                @Override
                public void run() {
                    handler.cancel();
                }
            });
    }

    /** Nome e password li scrive l'utente ogni volta: non vengono né salvati né provati. */
    private void askPassword(boolean firstTime) {
        String title = getString(R.string.admin_password_title);
        String text = getString(R.string.admin_password_text);
        if (!firstTime) {
            title = getString(R.string.admin_password_wrong);
            text = getString(R.string.admin_password_warning);
        }
        final EditText user = field(getString(R.string.admin_user),
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        final EditText password = field(getString(R.string.admin_password),
            InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = ui.column();
        box.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        box.addView(user, ui.below(0));
        box.addView(password, ui.below(8));
        ask(title, text, box, getString(R.string.admin_enter),
            new Runnable() {
                @Override
                public void run() {
                    answer(user.getText().toString(), password.getText().toString());
                }
            }, new Runnable() {
                @Override
                public void run() {
                    answer(null, null);
                }
            });
    }

    private EditText field(String hint, int variation) {
        EditText view = new EditText(this);
        view.setHint(hint);
        view.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        // La tastiera non deve imparare ciò che si scrive qui
        view.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        return view;
    }

    /** Risponde a tutte le richieste di password in attesa; user null per rinunciare. */
    private void answer(String user, String password) {
        List<HttpAuthHandler> handlers = new ArrayList<HttpAuthHandler>(waiting);
        waiting.clear();
        for (HttpAuthHandler handler : handlers) {
            if (user == null) {
                handler.cancel();
            } else {
                handler.proceed(user, password);
            }
        }
    }

    // ---------------------------------------------------------------- WebView

    /**
     * Il recinto: che cosa la pagina può raggiungere, e che cosa fare quando qualcosa va male.
     * Limite di WebView: qui non passano i rinvii delle risorse interne (immagini, riquadri) né
     * i WebSocket, quindi una pagina ostile ha ancora qualche via d'uscita.
     */
    private class Fence extends WebViewClient {

        /** Ogni richiesta della pagina. Non gira sul thread grafico: può aspettare il DNS. */
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view,
                                                          WebResourceRequest request) {
            if (request.isForMainFrame()) {
                arrived = false;
            }
            Uri uri = request.getUrl();
            if ("data".equals(uri.getScheme()) || "blob".equals(uri.getScheme())) {
                // Contenuto già dentro la pagina: non esce nulla
                return null;
            }
            Boolean own = lookUp(uri);
            if (own == null) {
                own = resolve(hostOf(uri));
            }
            if (own) {
                return null;
            }
            if (request.isForMainFrame()) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        refuse();
                    }
                });
            }
            return new WebResourceResponse("text/plain", "utf-8", 403, "Forbidden",
                new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
        }

        /** Collegamenti e rinvii della pagina principale: qui il DNS non si può aspettare. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Boolean own = lookUp(request.getUrl());
            if (own == null) {
                follow(request.getUrl());
            } else if (!own && request.isForMainFrame()) {
                refuse();
            }
            return own == null || !own;
        }

        @Override
        public void onPageCommitVisible(WebView view, String address) {
            arrived = true;
            if (panel == null) {
                shown = true;
                return;
            }
            // Dopo un errore può comparire la pagina vera oppure quella d'errore del browser,
            // che ha un indirizzo tutto suo: scopro solo la prima
            view.evaluateJavascript("location.protocol", new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String protocol) {
                    if (web != null && String.valueOf(protocol).startsWith("\"http")) {
                        shown = true;
                        hidePanel();
                    }
                }
            });
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            // Molti apparecchi chiudono male la connessione: se la pagina è comparsa va bene così
            if (!request.isForMainFrame() || arrived) {
                return;
            }
            if (String.valueOf(error.getDescription()).contains("ERR_CACHE_MISS")) {
                // Risposta a un modulo già inviato: non si può richiedere, vado ancora più indietro
                onBackPressed();
                return;
            }
            shown = false;
            if (error.getErrorCode() == ERROR_FAILED_SSL_HANDSHAKE) {
                // Dire che non risponde farebbe credere spento un apparecchio che invece c'è
                showPanel(R.drawable.ic_lock_open, getString(R.string.admin_cipher_title),
                    getString(R.string.admin_cipher_text), retryButton());
            } else {
                showPanel(R.drawable.ic_unplug, getString(R.string.admin_silent_title),
                    getString(R.string.admin_silent_text), retryButton());
            }
        }

        @Override
        public void onFormResubmission(WebView view, Message dontResend, Message resend) {
            // Rimandare un modulo può ripetere un riavvio o una modifica: riparto dall'inizio
            dontResend.sendToTarget();
            view.loadUrl(url);
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            if (isOwn(Uri.parse(error.getUrl()))) {
                askCertificate(handler);
            } else {
                handler.cancel();
            }
        }

        @Override
        public void onReceivedHttpAuthRequest(WebView view, HttpAuthHandler handler, String host,
                                              String realm) {
            if (!isOwn(Uri.parse("http://" + host))) {
                handler.cancel();
                return;
            }
            waiting.add(handler);
            if (waiting.size() == 1) {
                // Falso quando l'apparecchio ha appena rifiutato ciò che si è scritto
                askPassword(handler.useHttpAuthUsernamePassword());
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // Questa WebView non è più utilizzabile. Rispondere vero evita che cada anche l'app
            dropWeb();
            showPanel(R.drawable.ic_alert, getString(R.string.admin_crashed_title),
                getString(R.string.admin_crashed_text), retryButton());
            return true;
        }
    }

    /** Avanzamento e avvisi JavaScript: senza un WebChromeClient questi non comparirebbero. */
    private class Chrome extends WebChromeClient {

        @Override
        public void onProgressChanged(WebView view, int percent) {
            progress.setProgress(percent);
            int visibility = View.VISIBLE;
            if (percent >= 100) {
                visibility = View.INVISIBLE;
            }
            progress.setVisibility(visibility);
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            // Fotocamera e microfono del telefono: mai a una pagina
            request.deny();
        }
    }
}
