package com.ciunix.sentinella;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;

/**
 * Dice se chi tiene il telefono cammina o si è fermato, dall'accelerometro. Serve a spendere
 * le poche ricerche Wi-Fi concesse da Android nei punti in cui ci si ferma. Nessun permesso.
 */
class Motion implements SensorEventListener {

    private final SensorManager manager;
    private final Sensor sensor;
    private Finder.Steps steps = new Finder.Steps();

    Motion(Context context) {
        manager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        Sensor found = null;
        if (manager != null) {
            found = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        sensor = found;
    }

    void start() {
        steps = new Finder.Steps();
        if (sensor != null) {
            manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    void stop() {
        if (sensor != null) {
            manager.unregisterListener(this);
        }
    }

    Finder.Steps steps() {
        return steps;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        steps.add(SystemClock.elapsedRealtime(), event.values[0], event.values[1],
            event.values[2]);
    }

    @Override
    public void onAccuracyChanged(Sensor changed, int accuracy) {
        // Conta solo quanto l'accelerazione oscilla, non il suo valore esatto
    }
}
