package org.ezancr.app;

import android.content.Context;
import android.util.Log;

import org.ezancr.app.core.Ilce;
import org.ezancr.app.core.IlceAraci;
import org.ezancr.app.core.IlceListesi;
import org.ezancr.app.core.Istisnalar;
import org.ezancr.app.core.VakitServisi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Süreç ömürlü tek {@link VakitServisi}. Activity açılırken arka planda kurulur (gömülü ilçe kataloğu + istisna
 * tablosu); köprü çağrıları hazır olana kadar bekler. WebView, widget'lar ve alarmlar aynı servisten beslenir.
 */
final class Uygulama {
    private static final String TAG = "EzanVeri";

    private static VakitServisi servis;
    private static boolean basladi;

    private Uygulama() {}

    static synchronized void baslat(Context c) {
        if (basladi) return;
        basladi = true;
        final Context ac = c.getApplicationContext();
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            IlceListesi katalog = IlceListesi.BOS;
            Istisnalar istisnalar = Istisnalar.BOS;
            try {
                if (BuildConfig.DEBUG) {
                    katalog = IlceListesi.oku(VarlikPaketi.metin(ac, "veri/ilceler.csv"));
                    try {
                        katalog = katalog.birlesiklerle(VarlikPaketi.metin(ac, "veri/birlesik_ilceler.csv"));
                    } catch (IOException | RuntimeException e) {
                        Log.e(TAG, "Birleşik ilçe tablosu okunamadı; yalnız çizelgeler", e);
                    }
                    try {
                        katalog = katalog.dunyaIle(VarlikPaketi.metin(ac, "veri/dunya.csv"));
                    } catch (IOException | RuntimeException ignored) {}
                    istisnalar = Istisnalar.oku(VarlikPaketi.metin(ac, "veri/istisnalar.csv"));
                } else {
                    byte[] ilc = VarlikPaketi.paketten(ac, "veri/ilc");
                    byte[] bir = VarlikPaketi.paketten(ac, "veri/bir");
                    if (ilc != null) katalog = ikiliKatalog(ilc, bir);
                    byte[] dunB = VarlikPaketi.paketten(ac, "veri/dun");
                    if (dunB != null) katalog = katalog.dunyaIle(new String(dunB, StandardCharsets.UTF_8));
                    if (BuildConfig.ISTISNA_VAR) {
                        byte[] istB = VarlikPaketi.paketten(ac, "veri/ist");
                        if (istB != null && istB.length > Istisnalar.BASLIK.length() + 2) {
                            istisnalar = Istisnalar.oku(new String(istB, StandardCharsets.UTF_8));
                        }
                    }
                }
            } catch (IOException | RuntimeException e) {
                if (BuildConfig.DEBUG) Log.e(TAG, "Gömülü katalog/istisna tablosu okunamadı", e);
            }
            VakitServisi s = VakitServisi.hesap(katalog, istisnalar);
            if (BuildConfig.DEBUG) Log.i(TAG, "Vakit servisi hazır: " + (System.nanoTime() - t0) / 1_000_000 + " ms, "
                    + katalog.boyut() + " ilçe + " + katalog.birlesikler().size() + " birleşik, "
                    + istisnalar.boyut() + " istisna");
            synchronized (Uygulama.class) {
                servis = s;
                Uygulama.class.notifyAll();
            }
        }, "vakit-servisi");
        t.start();
    }

    private static int adet(String[] satirlar) {
        int n = satirlar.length;
        for (String s : satirlar) {
            for (int i = s.indexOf(':') + 1; i < s.length(); i++) if (s.charAt(i) == ',') n++;
        }
        return n;
    }

    private static int s16(byte[] b, int hi, int lo) {
        return (short) (((b[hi] & 0xFF) << 8) | (b[lo] & 0xFF));
    }

    private static int zz(byte[] b, int hi, int lo) {
        int z = ((b[hi] & 0xFF) << 8) | (b[lo] & 0xFF);
        return (z >>> 1) ^ -(z & 1);
    }

    private static int[] escOku(byte[] b, int[] pos, int n) {
        int[] a = new int[n];
        int p = pos[0];
        for (int i = 0; i < n; i++) {
            int v = b[p++];
            a[i] = v == -128 ? s16(b, p++, p++) : v;
        }
        pos[0] = p;
        return a;
    }

    /** Release paketindeki byte-plane ilçe + birleşik ilçe ikili verisini doğrudan {@link IlceListesi} yapar. */
    private static IlceListesi ikiliKatalog(byte[] b, byte[] birB) {
        int[] p = {0};
        while (p[0] < b.length && b[p[0]] != 0) p[0]++;
        String[] satirlar = new String(b, 0, p[0]++, StandardCharsets.UTF_8).split("\n");
        int toplam = adet(satirlar);
        int[] dids = escOku(b, p, toplam);
        int latHi = p[0], latLo = latHi + toplam, lonHi = latHi + toplam * 2, lonLo = latHi + toplam * 3;
        List<Ilce> ilceler = new ArrayList<>(toplam);
        Map<String, Ilce> kimlik = new HashMap<>(toplam * 2);
        int prevId = 0, pilat = 38000, pilon = 35000, idx = 0;
        for (String s : satirlar) {
            int c = s.indexOf(':');
            String il = s.substring(0, c);
            int ilat = 0, ilon = 0;
            boolean ilk = true;
            for (String ad : s.substring(c + 1).split(",", -1)) {
                prevId += dids[idx];
                int lat = (ilk ? pilat : ilat) + zz(b, latHi + idx, latLo + idx);
                int lon = (ilk ? pilon : ilon) + zz(b, lonHi + idx, lonLo + idx);
                if (ilk) { ilat = pilat = lat; ilon = pilon = lon; ilk = false; }
                idx++;
                String id = String.valueOf(prevId);
                Ilce ilce = new Ilce(id, il, ad.isEmpty() ? il : ad, lat / 1000.0, lon / 1000.0, 0);
                ilceler.add(ilce);
                kimlik.put(id, ilce);
            }
        }
        List<Ilce> birlesikler = new ArrayList<>();
        Set<String> gizli = new HashSet<>();
        if (birB != null && birB.length > 0) {
            int[] p2 = {0};
            while (p2[0] < birB.length && birB[p2[0]] != 0) p2[0]++;
            String[] bs = new String(birB, 0, p2[0]++, StandardCharsets.UTF_8).split("\n");
            int bTop = adet(bs);
            int[] dcoord = escOku(birB, p2, bTop * 2);
            int bi = 0;
            for (String s : bs) {
                int c = s.indexOf(':');
                Ilce ust = kimlik.get(s.substring(0, c));
                int ulat = ust != null ? (int) Math.round(ust.enlem * 1000.0) : 0;
                int ulon = ust != null ? (int) Math.round(ust.boylam * 1000.0) : 0;
                for (String ad : s.substring(c + 1).split(",", -1)) {
                    int g = birB[p2[0]++] & 0xFF;
                    if (ust != null) {
                        if (g == 1) gizli.add(ust.id);
                        birlesikler.add(new Ilce(ust.id + "-" + IlceAraci.normallestir(ad), ust.il, ad,
                                (ulat + dcoord[bi]) / 1000.0, (ulon + dcoord[bTop + bi]) / 1000.0, ust.rakim, ust.id));
                    }
                    bi++;
                }
            }
        }
        return IlceListesi.kur(ilceler, birlesikler, gizli);
    }

    static synchronized VakitServisi servis() {
        boolean kesildi = false;
        while (servis == null) {
            try {
                Uygulama.class.wait();
            } catch (InterruptedException e) {
                kesildi = true;
            }
        }
        if (kesildi) Thread.currentThread().interrupt();
        return servis;
    }
}
