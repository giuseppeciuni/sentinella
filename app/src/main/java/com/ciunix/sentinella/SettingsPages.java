package com.ciunix.sentinella;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;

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
        hero.setPadding(0, ui.dp(20), 0, ui.dp(18));
        String state = s(R.string.guard_off);
        String action = s(R.string.guard_activate);
        int ink = Ui.NIGHT_SOFT;
        if (enabled) {
            state = s(R.string.guard_on);
            action = s(R.string.guard_deactivate);
            ink = Ui.MINT;
        }
        host.addHeroTitle(hero, R.drawable.ic_guard, ink, Ui.NIGHT_RAISED, state,
            s(R.string.guard_explain));
        hero.addView(ui.button(R.drawable.ic_power, action, Ui.MINT, Ui.NIGHT,
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.setGuard(!enabled);
                }
            }), host.heroButton(16));
        host.root().addView(hero, ui.below(10));
        host.root().addView(ui.label(s(R.string.guard_fills_history), 16, Ui.TEXT, false),
            ui.below(14));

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
        host.root().addView(ui.label(s(R.string.guard_when_explain), 15, Ui.SOFT, false),
            ui.below(8));
        if (!enabled) {
            // La scelta si può fare anche a controllo spento, ma va detto che da sola non basta
            host.root().addView(ui.label(s(R.string.guard_when_needs_on), 15, Ui.TEXT, true),
                ui.below(6));
        }

        NotificationManager manager =
            (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
        if (!manager.areNotificationsEnabled()) {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName());
            host.addFix(s(R.string.guard_notifications_off),
                s(R.string.guard_turn_on_notifications), intent);
        }
        if (!Inspector.hasLocationPermission(host)) {
            host.addFix(s(R.string.guard_no_permission),
                s(R.string.fix_open_app_settings),
                host.appSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS));
        } else if (!Inspector.hasBackgroundPermission(host)) {
            addBackgroundRequest();
        }
        host.root().addView(ui.label(s(R.string.guard_fixed_notification), 15, Ui.SOFT,
            false), ui.below(16));
        host.root().addView(ui.label(s(R.string.guard_usual_rule), 15, Ui.SOFT, false),
            ui.below(8));
    }

    private void addBackgroundRequest() {
        LinearLayout box = ui.card();
        box.addView(ui.label(s(R.string.guard_background_why), 16, Ui.TEXT, false));
        box.addView(ui.secondary(0, s(R.string.guard_allow_always),
            new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                host.askBackground();
            }
        }), ui.below(12));
        host.root().addView(box, ui.below(12));
    }

    // ---------------------------------------------------------------- impostazioni

    void renderSettings() {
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
        host.root().addView(ui.label(s(R.string.settings_language_note), 15, Ui.SOFT, false),
            ui.below(10));
        host.addHeading(s(R.string.settings_display));
        host.root().addView(host.modeSwitch(false), ui.below(8));
        host.root().addView(ui.label(s(R.string.settings_display_note), 15, Ui.SOFT, false),
            ui.below(10));
        addSoundSettings();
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
        host.root().addView(ui.label(s(R.string.settings_sounds_note), 15, Ui.SOFT, false),
            ui.below(10));
        host.root().addView(ui.label(s(R.string.settings_sounds_notifications), 15, Ui.SOFT,
            false), ui.below(10));
        final Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName());
        host.root().addView(ui.secondary(0, s(R.string.settings_open_notifications),
            new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    host.launch(intent);
                }
            }), ui.below(10));
    }
}
