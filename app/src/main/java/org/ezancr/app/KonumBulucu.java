package org.ezancr.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Tek seferlik, kısa zaman aşımlı konum: yalnız ilçe tespiti için, uygulama açıkken. Sürekli dinleme
 * yok (konuma göre kullanımın seyrek arka plan isteği: {@link KonumTakibi}). Konum cihazdan çıkmaz, saklanmaz.
 *
 * <ol>
 *   <li>Bilinen son konum yeterince tazeyse ({@link #TAZE_MS}) hemen döner.</li>
 *   <li>Değilse açık sağlayıcılardan tek bir güncel konum istenir; ilk gelen kazanır.</li>
 *   <li>{@link #ZAMAN_ASIMI_MS} içinde gelmezse eldeki (daha eski) son konum, o da yoksa zaman aşımı döner.</li>
 * </ol>
 * Tüm çağrılar ve geri dönüşler ana iş parçacığındadır. İzin denetimi çağıranın işidir.
 */
final class KonumBulucu implements LocationListener, Runnable, java.util.concurrent.Executor,
        java.util.function.Consumer<Location> {

    interface Sonuc {
        /** konum null ise: durum "kapali" (konum servisleri kapalı) ya da "zaman-asimi". */
        void tamam(int istek, Location konum, String durum, boolean eski);
    }

    static final long TAZE_MS = 15 * 60 * 1000L;
    static final long ZAMAN_ASIMI_MS = 10_000L;
    /** İlçe tespiti için bundan eski konum kullanılmaz. */
    static final long EN_ESKI_MS = 7 * 24 * 3600 * 1000L;

    private final LocationManager lm;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Sonuc bekleyen;
    private int bekleyenIstek;
    private Location yedek;
    private final List<CancellationSignal> iptaller = new ArrayList<>();

    KonumBulucu(Context c) {
        lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
    }

    private static long yas(Location l) {
        return (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000L;
    }

    @SuppressLint("MissingPermission") // çağıran izni denetler
    @SuppressWarnings("deprecation")
    void bul(int istek, Sonuc sonuc) {
        iptal();
        if (lm == null) {
            sonuc.tamam(istek, null, "kapali", false);
            return;
        }
        List<String> saglayicilar = new ArrayList<>();
        for (String p : lm.getProviders(true)) {
            if (!LocationManager.PASSIVE_PROVIDER.equals(p)) saglayicilar.add(p);
        }
        Location son = null;
        for (String p : lm.getAllProviders()) {
            Location l;
            try {
                l = lm.getLastKnownLocation(p);
            } catch (SecurityException | IllegalArgumentException e) {
                l = null;
            }
            if (l != null && yas(l) < EN_ESKI_MS && (son == null || yas(l) < yas(son))) son = l;
        }
        if (son != null && yas(son) < TAZE_MS) {
            sonuc.tamam(istek, son, "tamam", false);
            return;
        }
        if (saglayicilar.isEmpty()) {
            if (son != null) sonuc.tamam(istek, son, "tamam", true);
            else sonuc.tamam(istek, null, "kapali", false);
            return;
        }
        bekleyen = sonuc;
        bekleyenIstek = istek;
        yedek = son;
        for (String p : saglayicilar) {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    CancellationSignal cs = new CancellationSignal();
                    iptaller.add(cs);
                    lm.getCurrentLocation(p, cs, this, this);
                } else {
                    lm.requestSingleUpdate(p, this, Looper.getMainLooper());
                }
            } catch (SecurityException | IllegalArgumentException e) {
                // bu sağlayıcıyı atla
            }
        }
        main.postDelayed(this, ZAMAN_ASIMI_MS);
    }

    @Override
    public void execute(Runnable r) {
        main.post(r);
    }

    @Override
    public void accept(Location l) {
        if (l != null) bitir(l, false);
    }

    @Override
    public void onLocationChanged(Location l) {
        bitir(l, false);
    }

    @Override public void onStatusChanged(String s, int i, Bundle b) {}
    @Override public void onProviderEnabled(String s) {}
    @Override public void onProviderDisabled(String s) {}

    @Override
    public void run() {
        bitir(yedek, yedek != null);
    }

    private void bitir(Location l, boolean eski) {
        Sonuc s = bekleyen;
        if (s == null) return;
        int istek = bekleyenIstek;
        bekleyen = null;
        iptal();
        s.tamam(istek, l, l != null ? "tamam" : "zaman-asimi", eski);
    }

    /** Bekleyen isteği sessizce bırakır (Activity kapanırken). */
    void iptal() {
        main.removeCallbacks(this);
        for (CancellationSignal cs : iptaller) cs.cancel();
        iptaller.clear();
        if (lm != null && Build.VERSION.SDK_INT < 30) {
            try {
                lm.removeUpdates(this);
            } catch (RuntimeException e) {
                // yok say
            }
        }
    }

    void kapat() {
        bekleyen = null;
        iptal();
    }
}
