package com.ciunix.sentinella;

import android.animation.ValueAnimator;
import android.app.Application;
import android.bluetooth.BluetoothAdapter;
import android.location.LocationManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.function.Predicate;

import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;

/**
 * Aiuti comuni alle prove: preparare il telefono finto e trovare nella pagina ciò che una
 * persona vedrebbe o toccherebbe. Protegge le prove da differenze casuali fra una classe e
 * l'altra nel modo di cercare un pulsante.
 */
class Aiuti {

    /** Permessi concessi, posizione e Bluetooth accesi, animazioni istantanee. */
    static void prepara() throws Exception {
        Application app = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        Shadows.shadowOf((LocationManager) app.getSystemService("location")).setLocationEnabled(true);
        Shadows.shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(true);
        Method scale = ValueAnimator.class.getDeclaredMethod("setDurationScale", float.class);
        scale.setAccessible(true);
        scale.invoke(null, 0f);
    }

    /** Il primo testo uguale a wanted, oppure null. */
    static View testo(View root, String wanted) {
        return cerca(root, v -> v instanceof TextView && wanted.contentEquals(((TextView) v).getText()));
    }

    /** Il primo elemento toccabile la cui descrizione comincia con start, oppure null. */
    static View descritta(View root, String start) {
        return cerca(root, v -> v.isClickable() && v.getContentDescription() != null
            && v.getContentDescription().toString().startsWith(start));
    }

    /** Il primo campo di testo, oppure null. */
    static EditText campo(View root) {
        return (EditText) cerca(root, v -> v instanceof EditText);
    }

    private static View cerca(View view, Predicate<View> wanted) {
        if (wanted.test(view)) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = cerca(group.getChildAt(i), wanted);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Tocca label, o il primo contenitore toccabile che la contiene. */
    static void tocca(View label) {
        View view = label;
        while (!view.isClickable()) {
            view = (View) view.getParent();
        }
        view.performClick();
    }

    /** Il gestore interno di nome Listener che una pagina passa alla fotocamera o al video. */
    static Object ascoltatore(Class<?> page, Object instance) throws Exception {
        for (Class<?> inner : page.getDeclaredClasses()) {
            if (inner.getSimpleName().equals("Listener")) {
                Constructor<?> maker = inner.getDeclaredConstructors()[0];
                maker.setAccessible(true);
                return maker.newInstance(instance);
            }
        }
        throw new IllegalStateException("nessun Listener in " + page.getSimpleName());
    }

    /** Ferma la radio e consegna alla pagina questi segnali, come se li avesse appena sentiti. */
    static void senti(MainActivity page, java.util.List<RadioRules.WifiNet> networks,
                      java.util.List<RadioRules.BleDevice> devices) throws Exception {
        Signals signals = page.signals();
        signals.live().stop();
        Fake.set(Signals.class, "networks", signals, networks);
        Fake.set(Signals.class, "devices", signals, devices);
        Fake.set(Signals.class, "heard", signals, true);
        Signals.Listener listener = (Signals.Listener) Fake.get(Signals.class, "listener", signals);
        if (listener != null) {
            listener.onSignals();
        }
    }

    /** Apre «Localizza» su un segnale ("wifi:..." o "ble:..."). */
    static void localizza(MainActivity page, String signal, String name, Symbol symbol) {
        Radar.Blip blip = new Radar.Blip();
        blip.key = signal;
        blip.label = name;
        blip.symbol = symbol;
        page.openLocate(blip);
    }

    /** Va a una pagina per nome: una sezione, una pagina che si apre da una sezione, o «lens». */
    static void vai(MainActivity page, String name) throws Exception {
        java.lang.reflect.Method pageOf = MainActivity.class.getDeclaredMethod("pageOf", Section.class);
        pageOf.setAccessible(true);
        for (Section section : Section.values()) {
            if (name.equals(pageOf.invoke(null, section))) {
                page.goTo(section);
                return;
            }
        }
        page.goTo(Section.CHECK);
        if (name.equals("lens")) {
            page.openLens(false);
        } else {
            page.open(name);
        }
    }
}
