package com.ciunix.sentinella;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.YuvImage;
import java.io.OutputStream;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;

/** Robolectric non sa comprimere YuvImage: qui lo fa passando da una Bitmap, solo i grigi. */
@Implements(YuvImage.class)
public class FakeYuv {
    @RealObject YuvImage real;

    @Implementation
    protected boolean compressToJpeg(Rect rect, int quality, OutputStream out) {
        byte[] y = real.getYuvData(); int w = real.getWidth(), h = real.getHeight(); int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) { int g = y[i] & 0xFF; px[i] = 0xFF000000 | g * 0x010101; }
        Bitmap b = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        boolean ok = b.compress(Bitmap.CompressFormat.JPEG, quality, out); b.recycle(); return ok;
    }
}
