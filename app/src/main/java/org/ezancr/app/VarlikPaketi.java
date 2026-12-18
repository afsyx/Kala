package org.ezancr.app;

import android.content.Context;
import android.content.res.AssetManager;

import org.ezancr.app.core.Lzma;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Release APK'da tek solid LZMA1 paketi ({@code assets/p.lz}) içinden varlıkları belleğe açar;
 * pakette yoksa (debug/tarayıcı geliştirme) doğrudan {@link AssetManager} üzerinden okur.
 */
final class VarlikPaketi {
    private VarlikPaketi() {}

    private static volatile Map<String, byte[]> paket;
    private static volatile boolean yuklendi;

    private static Map<String, byte[]> yukle(AssetManager am) {
        if (yuklendi) return paket;
        synchronized (VarlikPaketi.class) {
            if (yuklendi) return paket;
            try (InputStream in = am.open("p.lz")) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) >= 0) bos.write(buf, 0, n);
                byte[] ham = Lzma.ac(bos.toByteArray());
                Map<String, byte[]> m = new HashMap<>();
                int pos = 0;
                int sayi = ((ham[pos++] & 0xFF) << 8) | (ham[pos++] & 0xFF);
                for (int i = 0; i < sayi; i++) {
                    int adLen = ham[pos++] & 0xFF;
                    String ad = new String(ham, pos, adLen, StandardCharsets.UTF_8);
                    pos += adLen;
                    int vLen = ((ham[pos++] & 0xFF) << 24) | ((ham[pos++] & 0xFF) << 16)
                            | ((ham[pos++] & 0xFF) << 8) | (ham[pos++] & 0xFF);
                    byte[] v = new byte[vLen];
                    System.arraycopy(ham, pos, v, 0, vLen);
                    pos += vLen;
                    m.put(ad, v);
                }
                paket = m;
            } catch (IOException ignored) {
                paket = null;
            }
            yuklendi = true;
            return paket;
        }
    }

    static byte[] baytlar(Context c, String ad) throws IOException {
        AssetManager am = c.getAssets();
        Map<String, byte[]> m = yukle(am);
        if (m != null) {
            byte[] v = m.get(ad);
            if (v != null) return v;
        }
        try (InputStream in = am.open(ad, AssetManager.ACCESS_STREAMING)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) bos.write(buf, 0, n);
            return bos.toByteArray();
        }
    }

    static InputStream ac(AssetManager am, String ad) throws IOException {
        Map<String, byte[]> m = yukle(am);
        if (m != null) {
            byte[] v = m.get(ad);
            if (v != null) return new ByteArrayInputStream(v);
        }
        return am.open(ad, AssetManager.ACCESS_STREAMING);
    }

    static String metin(Context c, String ad) throws IOException {
        return new String(baytlar(c, ad), StandardCharsets.UTF_8);
    }

    static byte[] paketten(Context c, String ad) {
        Map<String, byte[]> m = yukle(c.getAssets());
        return m != null ? m.get(ad) : null;
    }
}
