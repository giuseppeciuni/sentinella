package com.ciunix.sentinella;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Mattoni grafici comuni alle schermate: colori, testi, icone, pulsanti.
 * Due ambienti: "carta", chiaro, per leggere; "notte", scuro, per i segnali dal vivo.
 */
class Ui {

    static final int PAGE = 0xFFEAF1EF;
    static final int CARD = 0xFFFFFFFF;
    static final int TEXT = 0xFF14201D;
    static final int SOFT = 0xFF465651;
    static final int LINE = 0xFFD3DFDB;
    /** L'esempio scritto in una casella ancora vuota. */
    private static final int HINT = 0xFF6B7A75;
    static final int BRAND = 0xFF0F5C50;
    static final int BRAND_TINT = 0xFFD6E8E3;
    static final int ALERT = 0xFFB3261E;
    static final int ALERT_TINT = 0xFFF9DDDA;
    static final int WARN = 0xFF8F5200;
    static final int WARN_TINT = 0xFFFBE6C8;
    static final int NEUTRAL = 0xFF44525E;
    static final int NEUTRAL_TINT = 0xFFDFE6E9;
    static final int WHITE = 0xFFFFFFFF;
    static final int ONLINE = 0xFF1F9D6B;
    static final int ONLINE_TINT = 0xFFD7F0E4;

    static final int NIGHT = 0xFF0A2823;
    static final int NIGHT_RAISED = 0xFF123B34;
    static final int NIGHT_LINE = 0xFF1D433C;
    static final int NIGHT_AXIS = 0xFF2A5A51;
    static final int NIGHT_TEXT = 0xFFE6F3EF;
    static final int NIGHT_SOFT = 0xFFA5C4BC;
    static final int MINT = 0xFF63D8BF;
    static final int ALERT_GLOW = 0xFFFF8B7D;
    static final int WARN_GLOW = 0xFFFFC061;
    static final int QUIET_GLOW = 0xFF8FB0A7;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** Sotto questa misura un'icona nel cerchio porta un contrassegno più piccolo. */
    private static final int SMALL_BADGE_DP = 40;
    /** Sotto questa larghezza, corretta per la grandezza dei caratteri, si va in verticale. */
    private static final int CRAMPED_DP = 320;

    private final Context context;
    /** Lingua dei testi che arrivano dal motore: la stessa delle schermate. */
    final Lang lang;

    Ui(Context context) {
        this.context = context;
        this.lang = Locales.lang(context);
    }

    int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
            context.getResources().getDisplayMetrics()));
    }

    /** Vero se schermo stretto e caratteri grandi lasciano poco posto: meglio impilare. */
    boolean isCramped() {
        Configuration configuration = context.getResources().getConfiguration();
        return configuration.screenWidthDp / configuration.fontScale < CRAMPED_DP;
    }

    // ---------------------------------------------------------------- colori per gravità

    static int levelColor(Verdict.Level level) {
        if (level == Verdict.Level.ALERT) {
            return ALERT;
        }
        if (level == Verdict.Level.WARN) {
            return WARN;
        }
        return BRAND;
    }

    /** Colore di una voce: rosso o ambra se va guardata, verde se è nota, grigio altrimenti. */
    static int inkOf(Verdict.Finding finding) {
        if (finding.isActive()) {
            return levelColor(finding.level);
        }
        if (finding.trusted) {
            return BRAND;
        }
        return NEUTRAL;
    }

    /** Sfondo chiaro abbinato a uno dei colori di inkOf. */
    static int tintOf(int ink) {
        if (ink == ALERT) {
            return ALERT_TINT;
        }
        if (ink == WARN) {
            return WARN_TINT;
        }
        if (ink == BRAND) {
            return BRAND_TINT;
        }
        if (ink == ONLINE) {
            return ONLINE_TINT;
        }
        return NEUTRAL_TINT;
    }

    /** Colore di un'onda sul pannello scuro. */
    static int glowOf(Waves.Tone tone) {
        if (tone == Waves.Tone.ALERT) {
            return ALERT_GLOW;
        }
        if (tone == Waves.Tone.WARN) {
            return WARN_GLOW;
        }
        if (tone == Waves.Tone.OWN) {
            return MINT;
        }
        return QUIET_GLOW;
    }

    // ---------------------------------------------------------------- disegni

    static int drawableOf(Symbol symbol) {
        switch (symbol) {
            case CAMERA:
                return R.drawable.ic_camera;
            case MINI_CAMERA:
                return R.drawable.ic_camera_mini;
            case RECORDER:
                return R.drawable.ic_recorder;
            case DOORBELL:
                return R.drawable.ic_doorbell;
            case SPEAKER:
                return R.drawable.ic_speaker;
            case TV:
                return R.drawable.ic_tv;
            case BABY_MONITOR:
                return R.drawable.ic_baby;
            case SMART:
                return R.drawable.ic_plug;
            case VACUUM:
                return R.drawable.ic_vacuum;
            case ROUTER:
                return R.drawable.ic_router;
            case COMPUTER:
                return R.drawable.ic_computer;
            case PHONE:
                return R.drawable.ic_phone;
            case PRINTER:
                return R.drawable.ic_printer;
            case CONSOLE:
                return R.drawable.ic_console;
            case STORAGE:
                return R.drawable.ic_storage;
            case WATCH:
                return R.drawable.ic_watch;
            case HEADPHONES:
                return R.drawable.ic_headphones;
            case TRACKER:
                return R.drawable.ic_tag;
            case BLUETOOTH:
                return R.drawable.ic_bluetooth;
            case WIFI:
                return R.drawable.ic_wifi;
            case WIFI_CAMERA:
                return R.drawable.ic_wifi_camera;
            case WIFI_TRAP:
                return R.drawable.ic_wifi_trap;
            case WIFI_OPEN:
                return R.drawable.ic_lock_open;
            case INTERCEPTION:
                return R.drawable.ic_intercept;
            default:
                return R.drawable.ic_unknown;
        }
    }

    static int drawableOf(Advice.Sign sign) {
        switch (sign) {
            case PHOTO:
                return R.drawable.ic_photo;
            case COVER:
                return R.drawable.ic_cover;
            case CALL:
                return R.drawable.ic_call;
            case UNPLUG:
                return R.drawable.ic_unplug;
            case MUTE:
                return R.drawable.ic_speaker;
            case MESSAGE:
                return R.drawable.ic_message;
            case WALK:
                return R.drawable.ic_move;
            case CELLULAR:
                return R.drawable.ic_cellular;
            case ADMIN:
                return R.drawable.ic_gear;
            case TORCH:
                return R.drawable.ic_torch;
            case EYE_OFF:
                return R.drawable.ic_eye_off;
            case CAMERA:
                return R.drawable.ic_camera;
            case MINI_CAMERA:
                return R.drawable.ic_camera_mini;
            case WIFI:
                return R.drawable.ic_wifi;
            case DEVICES:
                return R.drawable.ic_devices;
            case TAG:
                return R.drawable.ic_tag;
            default:
                return R.drawable.ic_search;
        }
    }

    ImageView icon(int drawable, int color, int sizeDp) {
        ImageView view = new ImageView(context);
        view.setImageResource(drawable);
        view.setImageTintList(ColorStateList.valueOf(color));
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        // Il significato lo dice il testo accanto: chi ascolta lo schermo lo sentirebbe due volte
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    /** Icona dentro un cerchio colorato, con un contrassegno facoltativo ("!", "?", spunta). */
    FrameLayout badge(int drawable, int ink, int tint, int sizeDp, String mark) {
        FrameLayout box = new FrameLayout(context);
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        box.setClipChildren(false);
        box.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        View disc = new View(context);
        disc.setBackground(circle(tint));
        box.addView(disc, new FrameLayout.LayoutParams(MATCH, MATCH));
        int size = dp(sizeDp * 0.54f);
        box.addView(icon(drawable, ink, 1), new FrameLayout.LayoutParams(size, size,
            Gravity.CENTER));
        if (!mark.isEmpty()) {
            float markDp = Math.max(20, sizeDp * 0.3f);
            float textDp = Math.max(12, sizeDp * 0.17f);
            float rimDp = 2;
            if (sizeDp < SMALL_BADGE_DP) {
                // Su un disegno piccolo il segno di sempre ne coprirebbe metà
                markDp = 14;
                textDp = 9;
                rimDp = 1.5f;
            }
            int markSize = dp(markDp);
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(markSize, markSize,
                Gravity.END | Gravity.BOTTOM);
            GradientDrawable dot = circle(ink);
            dot.setStroke(dp(rimDp), CARD);
            if (mark.equals(CHECK)) {
                ImageView check = icon(R.drawable.ic_check, WHITE, 1);
                int inset = markSize / 4;
                check.setPadding(inset, inset, inset, inset);
                check.setBackground(dot);
                box.addView(check, corner);
            } else {
                TextView text = label(mark, 12, WHITE, true);
                text.setGravity(Gravity.CENTER);
                text.setIncludeFontPadding(false);
                text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, textDp);
                text.setBackground(dot);
                box.addView(text, corner);
            }
        }
        return box;
    }

    /** Contrassegno "spunta" per badge. */
    static final String CHECK = "check";

    /** Icona di una voce: colore secondo la gravità, contrassegno secondo ciò che se ne sa. */
    FrameLayout badge(Verdict.Finding finding, int sizeDp) {
        int ink = inkOf(finding);
        String mark = "";
        if (finding.trusted) {
            mark = CHECK;
        } else if (finding.isActive() && finding.level == Verdict.Level.ALERT) {
            mark = "!";
        } else if (finding.guess || !finding.identified) {
            mark = "?";
        }
        return badge(drawableOf(finding.symbol), ink, tintOf(ink), sizeDp, mark);
    }

    // ---------------------------------------------------------------- forme

    GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    GradientDrawable circle(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        return shape;
    }

    /** Aggiunge l'onda che segue il dito. */
    Drawable pressable(GradientDrawable shape) {
        return new RippleDrawable(ColorStateList.valueOf(0x2A0F5C50), shape, null);
    }

    // ---------------------------------------------------------------- testi

    TextView label(String text, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setLineSpacing(0, 1.12f);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    /** Testo a spaziatura fissa, per indirizzi e numeri da confrontare. */
    TextView mono(String text, int sizeSp, int color) {
        TextView view = label(text, sizeSp, color, false);
        view.setTypeface(Typeface.MONOSPACE);
        return view;
    }

    /** Limita le righe: ciò che non ci sta finisce con i puntini. */
    TextView lines(TextView view, int max) {
        view.setMaxLines(max);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    // ---------------------------------------------------------------- contenitori

    LinearLayout column() {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    LinearLayout line() {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    LinearLayout card() {
        LinearLayout box = column();
        box.setBackground(rounded(CARD, 22));
        int pad = dp(16);
        box.setPadding(pad, pad, pad, pad);
        return box;
    }

    /** Pannello scuro per i segnali. */
    LinearLayout night() {
        LinearLayout box = column();
        box.setBackground(rounded(NIGHT, 28));
        return box;
    }

    /** A tutta larghezza, con un margine sopra. */
    LinearLayout.LayoutParams below(int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.topMargin = dp(topDp);
        return params;
    }

    /** Larga quanto serve, con un margine a sinistra. */
    LinearLayout.LayoutParams beside(int leftDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(WRAP, WRAP);
        params.leftMargin = dp(leftDp);
        return params;
    }

    /** Occupa lo spazio che resta nella riga. */
    LinearLayout.LayoutParams rest(int leftDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, WRAP, 1.0f);
        params.leftMargin = dp(leftDp);
        return params;
    }

    // ---------------------------------------------------------------- pulsanti

    /** Pulsante grande con icona e testo; drawable 0 per il solo testo. */
    LinearLayout button(int drawable, String text, int background, int ink,
                        View.OnClickListener listener) {
        LinearLayout box = line();
        box.setGravity(Gravity.CENTER);
        box.setMinimumHeight(dp(56));
        box.setPadding(dp(16), dp(10), dp(16), dp(10));
        box.setBackground(pressable(rounded(background, 18)));
        if (drawable != 0) {
            box.addView(icon(drawable, ink, 24));
        }
        TextView label = label(text, 17, ink, true);
        label.setGravity(Gravity.CENTER);
        if (drawable != 0) {
            box.addView(label, beside(10));
        } else {
            box.addView(label);
        }
        makeButton(box, text, listener);
        return box;
    }

    /** Casella dove si scrive, su una riga. Chi la usa le dà il tipo di tastiera e un nome. */
    EditText field(String hint, String text) {
        EditText field = new EditText(context);
        field.setId(View.generateViewId());
        field.setText(text);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        field.setTextColor(TEXT);
        field.setHintTextColor(HINT);
        return field;
    }

    void hideKeyboard(View field) {
        InputMethodManager keyboard =
            (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    LinearLayout primary(int drawable, String text, View.OnClickListener listener) {
        return button(drawable, text, BRAND, WHITE, listener);
    }

    LinearLayout secondary(int drawable, String text, View.OnClickListener listener) {
        return button(drawable, text, BRAND_TINT, BRAND, listener);
    }

    /** Pulsante piccolo, da mettere in fondo a una riga. */
    LinearLayout chipButton(int drawable, String text, int background, int ink,
                            View.OnClickListener listener) {
        LinearLayout box = line();
        box.setGravity(Gravity.CENTER);
        box.setMinimumHeight(dp(48));
        box.setMinimumWidth(dp(48));
        box.setPadding(dp(12), dp(6), dp(12), dp(6));
        box.setBackground(pressable(rounded(background, 16)));
        if (drawable != 0) {
            box.addView(icon(drawable, ink, 22));
        }
        if (!text.isEmpty()) {
            TextView label = label(text, 14, ink, true);
            if (drawable != 0) {
                box.addView(label, beside(6));
            } else {
                box.addView(label);
            }
        }
        makeButton(box, text, listener);
        return box;
    }

    /**
     * Riga con simbolo, testi e un pulsante in fondo (null se non serve). Se il posto manca il
     * pulsante scende sotto, invece di schiacciare i testi.
     */
    LinearLayout actionRow(View badge, View texts, View action, int background) {
        LinearLayout content = line();
        content.addView(badge);
        content.addView(texts, rest(12));
        LinearLayout box = line();
        if (action != null && isCramped()) {
            box = column();
            box.addView(content, below(0));
            box.addView(action, below(10));
        } else {
            box.addView(content, rest(0));
            if (action != null) {
                box.addView(action, beside(8));
            }
        }
        box.setBackground(pressable(rounded(background, 20)));
        int pad = dp(12);
        box.setPadding(pad, pad, pad, pad);
        return box;
    }

    /** Solo icona: il nome serve a chi ascolta lo schermo. */
    FrameLayout iconButton(int drawable, String name, int ink, View.OnClickListener listener) {
        FrameLayout box = new FrameLayout(context);
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        box.setBackground(pressable(circle(0x00FFFFFF)));
        box.addView(icon(drawable, ink, 1), new FrameLayout.LayoutParams(dp(26), dp(26),
            Gravity.CENTER));
        makeButton(box, name, listener);
        return box;
    }

    /** Rende toccabile un contenitore e lo presenta come un pulsante. */
    void makeButton(View view, String name, View.OnClickListener listener) {
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(listener);
        view.setContentDescription(name);
    }

    /** Riceve la scelta fatta in un selettore. */
    interface Choice {
        void onChosen(int index);
    }

    /**
     * Selettore a due o più voci, una sola accesa. La voce toccata si accende da sé: non tutte le
     * pagine si ridisegnano dopo una scelta, e una scelta che non si vede sembra un guasto.
     */
    LinearLayout segments(int[] drawables, String[] names, int selected, final boolean night,
                          final Choice choice) {
        int track = BRAND_TINT;
        if (night) {
            track = NIGHT_RAISED;
        }
        boolean withIcons = drawables != null && !isCramped();
        int size = 14;
        int side = 8;
        if (names.length > 2 && isCramped()) {
            // Tre voci con i caratteri grandi si troncherebbero: un poco più piccole ci stanno
            size = 12;
            side = 3;
        }
        final LinearLayout box = line();
        box.setBackground(rounded(track, 26));
        box.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int index = 0; index < names.length; index++) {
            final int position = index;
            LinearLayout item = line();
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(dp(44));
            item.setPadding(dp(side), dp(4), dp(side), dp(4));
            if (withIcons) {
                item.addView(icon(drawables[index], BRAND, 20));
            }
            TextView text = lines(label(names[index], size, BRAND, true), 1);
            if (withIcons) {
                item.addView(text, beside(6));
            } else {
                item.addView(text);
            }
            makeButton(item, names[index], new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    lightUp(box, position, night);
                    choice.onChosen(position);
                }
            });
            box.addView(item, new LinearLayout.LayoutParams(0, WRAP, 1.0f));
        }
        lightUp(box, selected, night);
        return box;
    }

    /** Accende una voce del selettore e spegne le altre. */
    private void lightUp(LinearLayout segments, int selected, boolean night) {
        int offInk = BRAND;
        int onInk = WHITE;
        int onBack = BRAND;
        if (night) {
            offInk = NIGHT_SOFT;
            onInk = NIGHT;
            onBack = MINT;
        }
        for (int index = 0; index < segments.getChildCount(); index++) {
            LinearLayout item = (LinearLayout) segments.getChildAt(index);
            boolean on = index == selected;
            int ink = offInk;
            GradientDrawable back = rounded(0x00FFFFFF, 22);
            if (on) {
                ink = onInk;
                back = rounded(onBack, 22);
            }
            item.setBackground(pressable(back));
            item.setSelected(on);
            for (int part = 0; part < item.getChildCount(); part++) {
                View view = item.getChildAt(part);
                if (view instanceof ImageView) {
                    ((ImageView) view).setImageTintList(ColorStateList.valueOf(ink));
                } else {
                    ((TextView) view).setTextColor(ink);
                }
            }
        }
    }

    /** Etichetta colorata che riassume uno stato. */
    TextView chip(String text, int ink) {
        TextView view = label(text, 14, ink, true);
        view.setBackground(rounded(tintOf(ink), 16));
        view.setPadding(dp(12), dp(5), dp(12), dp(5));
        return view;
    }

    /** Pallino verde pieno se è in rete, vuoto se non c'è, seguito dal testo. */
    LinearLayout status(String text, boolean online, int sizeSp) {
        LinearLayout box = line();
        View dot = new View(context);
        GradientDrawable shape = circle(ONLINE);
        if (!online) {
            shape = circle(0x00FFFFFF);
            shape.setStroke(dp(2), 0xFF7C8B86);
        }
        dot.setBackground(shape);
        box.addView(dot, new LinearLayout.LayoutParams(dp(9), dp(9)));
        box.addView(label(text, sizeSp, SOFT, false), beside(6));
        return box;
    }
}
