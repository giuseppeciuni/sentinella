package com.ciunix.sentinella;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Le Impostazioni e la pagina del controllo continuo. */
class SettingsPages {

    private final MainActivity host;
    private final Ui ui;

    SettingsPages(MainActivity host, Ui ui) {
        this.host = host;
        this.ui = ui;
    }

    private String s(int id, Object... args) {
        return host.getString(id, args);
    }

    // ---------------------------------------------------------------- controllo continuo

    void renderGuard() {
        final boolean enabled = GuardService.isEnabled(host);
        LinearLayout hero = ui.night();
        hero.setPadding(0, ui.dp(18), 0, ui.dp(16));
        String state = s(R.string.guard_off);
        String action = s(R.string.guard_activate);
        int ink = Ui.NIGHT_SOFT;
        int button = Ui.MINT;
        int buttonInk = Ui.NIGHT;
        if (enabled) {
            state = s(R.string.guard_on);
            action = s(R.string.guard_deactivate);
            ink = Ui.MINT;
            button = Ui.NIGHT_RAISED;
            buttonInk = Ui.NIGHT_TEXT;
        }
        host.addHeroTitle(hero, R.drawable.ic_guard, ink, Ui.NIGHT_RAISED, state,
            s(R.string.controllo_guard_every));
        hero.addView(ui.button(R.drawable.ic_power, action, button, buttonInk,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.setGuard(!enabled);
                }
            }), host.heroButton(16));
        host.root().addView(hero, ui.below(4));

        // Ciò che impedisce gli avvisi viene subito dopo lo stato: è la prima cosa da sistemare
        if (!notificationsOn()) {
            host.addFix(s(R.string.guard_notifications_off),
                s(R.string.guard_turn_on_notifications), notificationSettings());
        }
        if (!Inspector.hasLocationPermission(host)) {
            host.addFix(s(R.string.guard_no_permission),
                s(R.string.fix_open_app_settings),
                host.appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        } else if (!Inspector.hasBackgroundPermission(host)) {
            addBackgroundRequest();
        }

        host.addHeading(s(R.string.guard_when_heading));
        int selected = 0;
        if (GuardService.isTellingNew(host)) {
            selected = 1;
        }
        host.root().addView(ui.segments(new int[] {R.drawable.ic_shield, R.drawable.ic_devices},
            new String[] {s(R.string.guard_when_suspicious),
                s(R.string.guard_when_new)},
            selected, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    GuardService.setTellingNew(host, index == 1);
                    host.render();
                }
            }), ui.below(8));
        if (!enabled) {
            // La scelta si può fare anche a controllo spento, ma va detto che da sola non basta
            host.root().addView(ui.label(s(R.string.guard_when_needs_on), 15, Ui.SOFT, false),
                ui.below(8));
        }
        // Chi si fida del silenzio sbaglia: questa riga resta anche se le spiegazioni sono altrove
        host.root().addView(ui.label(s(R.string.guard_usual_rule), 14, Ui.SOFT, false),
            ui.below(22));
    }

    private void addBackgroundRequest() {
        LinearLayout box = ui.card();
        box.addView(ui.label(s(R.string.guard_background_why), 15, Ui.TEXT, false));
        box.addView(ui.secondary(0, s(R.string.guard_allow_always),
            new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.askBackground();
            }
        }), ui.below(12));
        host.root().addView(box, ui.below(12));
    }

    private boolean notificationsOn() {
        NotificationManager manager =
            (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
        return manager.areNotificationsEnabled();
    }

    private Intent notificationSettings() {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName());
        return intent;
    }

    // ---------------------------------------------------------------- impostazioni

    void renderSettings() {
        host.addHeading(s(R.string.settings_display));
        host.root().addView(host.modeSwitch(false), ui.below(8));
        addLanguage();
        addSoundSettings();
        addNotifications();
        String guard = s(R.string.guard_off);
        if (GuardService.isEnabled(host)) {
            guard = s(R.string.controllo_guard_on);
        }
        host.root().addView(link(R.drawable.ic_guard, s(R.string.menu_guard), guard,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.open(MainActivity.PAGE_GUARD);
                }
            }), ui.below(10));
        TextView version = ui.label(s(R.string.controllo_version, versionName()), 14, Ui.SOFT,
            false);
        version.setGravity(Gravity.CENTER);
        host.root().addView(version, ui.below(28));
    }

    private void addLanguage() {
        host.addHeading(s(R.string.settings_language));
        final String[] codes = new String[Locales.CHOICES.length];
        String[] names = new String[Locales.CHOICES.length];
        int selected = 0;
        String saved = Locales.saved(host);
        for (int index = 0; index < Locales.CHOICES.length; index++) {
            codes[index] = Locales.CHOICES[index][0];
            names[index] = Locales.CHOICES[index][1];
            if (codes[index].isEmpty()) {
                names[index] = s(R.string.settings_language_system);
            }
            if (codes[index].equals(saved)) {
                selected = index;
            }
        }
        host.root().addView(ui.segments(null, names, selected, false, new Ui.Choice() {
            @Override
            public void onChosen(int index) {
                host.setLanguage(codes[index]);
            }
        }), ui.below(8));
    }

    private void addSoundSettings() {
        host.addHeading(s(R.string.settings_sounds));
        int selected = 1;
        if (Beeper.isOn(host)) {
            selected = 0;
        }
        host.root().addView(ui.segments(new int[] {R.drawable.ic_volume, R.drawable.ic_volume_off},
            new String[] {s(R.string.settings_sounds_on),
                s(R.string.settings_sounds_off)},
            selected, false,
            new Ui.Choice() {
                @Override
                public void onChosen(int index) {
                    Beeper.setOn(host, index == 0);
                    if (index == 0 && Beeper.isPhoneSilent(host)) {
                        host.toast(s(R.string.sounds_phone_silent));
                    } else {
                        // Chi li accende sente subito come suonano; spenti, questo tace da sé
                        host.beeper().found();
                    }
                    host.render();
                }
            }), ui.below(8));
        // Un suono può tradire chi cerca: lo si dice qui, dove si sceglie
        host.root().addView(ui.label(s(R.string.controllo_sounds_heard), 14, Ui.SOFT, false),
            ui.below(8));
    }

    private void addNotifications() {
        String state = s(R.string.controllo_notifications_on);
        if (!notificationsOn()) {
            state = s(R.string.controllo_notifications_off);
        }
        host.root().addView(link(R.drawable.ic_message, s(R.string.controllo_notifications),
            state, new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.launch(notificationSettings());
                }
            }), ui.below(28));
    }

    /** Riga che porta altrove: icona, nome, stato, freccia. */
    private LinearLayout link(int icon, String name, String state,
                              View.OnClickListener listener) {
        LinearLayout row = ui.line();
        row.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        row.setBackground(ui.pressable(ui.rounded(Ui.CARD, 20)));
        row.addView(ui.badge(icon, Ui.BRAND, Ui.BRAND_TINT, 40, ""));
        LinearLayout texts = ui.column();
        texts.addView(ui.label(name, 17, Ui.TEXT, true));
        texts.addView(ui.label(state, 14, Ui.SOFT, false), ui.below(1));
        row.addView(texts, ui.rest(12));
        row.addView(ui.icon(R.drawable.ic_chevron, Ui.SOFT, 22), ui.beside(6));
        ui.makeButton(row, name + ", " + state, listener);
        return row;
    }

    /** La versione dell'app, letta dal pacchetto: scritta a mano resterebbe indietro. */
    @SuppressWarnings("deprecation")
    private String versionName() {
        try {
            return host.getPackageManager().getPackageInfo(host.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException error) {
            return "?";
        }
    }
}
