package com.ciunix.sentinella;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import java.io.File;
import java.io.FileOutputStream;

/** Fotografa una pagina in un PNG di build/schermate: le prove le guardano gli occhi. */
class Shot {
    /** Fotografa la schermata; se tall e' vero allunga la pagina fino a contenerla tutta. */
    static void take(Activity activity, String name, boolean tall) throws Exception {
        View decor = activity.getWindow().getDecorView();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        int width = activity.getResources().getDisplayMetrics().widthPixels;
        int height = activity.getResources().getDisplayMetrics().heightPixels;
        layout(decor, width, height);
        if (tall) {
            ScrollView scroll = findScroll(decor);
            if (scroll != null && scroll.getChildCount() > 0) {
                int need = scroll.getChildAt(0).getMeasuredHeight() + (height - scroll.getMeasuredHeight());
                height = Math.max(height, need);
                layout(decor, width, height);
            }
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        decor.draw(new Canvas(bitmap));
        try (FileOutputStream out = new FileOutputStream(new File(cartella(), name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** La cartella delle schermate, lab/build/schermate: si apre con qualunque visore. */
    static File cartella() {
        File dir = new File(System.getProperty("shots.dir"));
        dir.mkdirs();
        return dir;
    }

    static void layout(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    static ScrollView findScroll(View view) {
        if (view instanceof ScrollView) return (ScrollView) view;
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                ScrollView s = findScroll(((ViewGroup) view).getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }
}
