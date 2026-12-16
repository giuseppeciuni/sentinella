package com.ciunix.sentinella;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Verso dove guarda chi tiene il telefono. Serve a capire da che parte arriva un segnale
 * girando su sé stessi. Non usa la posizione e non richiede permessi.
 */
class Compass implements SensorEventListener {

    private final SensorManager manager;
    private final Sensor sensor;
    private final float[] matrix = new float[9];
    private double heading = Double.NaN;

    Compass(Context context) {
        manager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        Sensor best = null;
        if (manager != null) {
            best = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (best == null) {
                best = manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR);
            }
        }
        sensor = best;
    }

    /** Falso sui telefoni senza bussola: lì la ricerca della direzione non si può fare. */
    boolean isAvailable() {
        return sensor != null;
    }

    void start() {
        if (sensor != null) {
            manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    void stop() {
        if (sensor != null) {
            manager.unregisterListener(this);
        }
    }

    /** Gradi da nord, oppure NaN finché il sensore non ha ancora parlato. */
    double heading() {
        return heading;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        SensorManager.getRotationMatrixFromVector(matrix, event.values);
        heading = Finder.heading(matrix);
    }

    @Override
    public void onAccuracyChanged(Sensor changed, int accuracy) {
        // Conta solo la differenza fra una direzione e l'altra, non il nord esatto
    }
}
