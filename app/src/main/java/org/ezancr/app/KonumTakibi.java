package org.ezancr.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.location.LocationRequest;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import java.util.List;

import org.ezancr.app.core.IlceTakibi;
import org.ezancr.app.core.JsonYazici;

/**
 * Konuma göre kullanım. Varsayılan kapalı; yalnız Ayarlar'da "Konuma göre kullan" açılınca çalışır.
 *
 * <p>Yöntem (Google Play servisleri yok, yeni bağımlılık yok, sürekli çalışan servis yok, {@code setAlarmClock} yok):
 * <ol>
 *   <li><b>Pasif sağlayıcı</b> ({@link LocationManager#PASSIVE_PROVIDER}) — başka uygulamaların zaten aldığı
 *       konumlardan pay alır; kendi başına hiçbir donanımı açmaz (pil maliyeti yok).</li>
 *   <li><b>Seyrek etkin istek</b> — {@link #etkinSaglayici}: Android 12+'da platformun birleşik sağlayıcısı (dengeli
 *       güç), yoksa ağ sağlayıcısı, o da yoksa GPS; {@link #ARALIK_MS} aralık, {@link #EN_AZ_MESAFE_M} en az
 *       mesafe.</li>
 *   <li>İkisi de {@link PendingIntent} ile {@link KonumAlici}'ya teslim edilir: uygulama süreci kapalıyken de
 *       sistem teslim anında süreci kısa süreliğine başlatır. Kayıt yeniden başlatmada ve güncellemede silinir;
 *       {@link Zamanlayici} her çalışmada (açılış, BOOT_COMPLETED, MY_PACKAGE_REPLACED, vakit geçişleri) kaydı
 *       yeniler.</li>
 *   <li>Fırsatçı denetim: planlayıcı zaten uyandığında (vakit geçişleri, gece yarısı, açılış) sistemin bildiği son
 *       konuma bakılır ({@link #sonBilineniUygula}); ek uyanma yok.</li>
 *   <li>Uygulama öne gelince tek seferlik güncel konum ({@link MainActivity}).</li>
 * </ol>
 * Android 8+ arka plandaki uygulamalara konumu saatte yalnız birkaç kez (varsayılan ~30 dakikada bir) teslim eder;
 * Doze'da teslim bakım pencerelerine ertelenir. Bu yüzden ilçe değişimi uygulama kapalıyken gerçekçi olarak
 * 30 dakika – birkaç saat içinde yansır; uygulama açılınca hemen.
 *
 * <p>Konum saklanmaz ve kayda (logcat) yazılmaz: yalnız seçilen ilçe ve son kontrol zamanı saklanır.
 */
final class KonumTakibi {
    private KonumTakibi() {}

    static final String TAG = "EzanKonum";
    /** Ayar anahtarları (JS ile ortak). */
    static final String ACIK = "konum_takip";       // "1" = açık
    static final String SON = "konum_son";          // son konum denetiminin zamanı (epoch ms)
    static final String DEGISIM = "konum_degisim";  // son ilçe değişiminin zamanı (epoch ms)
    /** Son uygulanan konumun zamanı (Location.getTime); aynı konumu ikinci kez işlememek için. */
    private static final String SON_FIX = "konum_son_fix";

    static final String EYLEM = "org.ezancr.app.action.KONUM";
    static final long ARALIK_MS = 30 * 60 * 1000L;
    static final long EN_KISA_ARALIK_MS = 10 * 60 * 1000L;
    static final float EN_AZ_MESAFE_M = 1000f;
    /** Fırsatçı denetimde bundan eski "son bilinen konum" kullanılmaz. */
    static final long SON_BILINEN_EN_ESKI_MS = 30 * 60 * 1000L;
    /** Yalnız debug derlemesinde, emülatör denemesi için aralığı kısaltan ayar (ms). */
    private static final String TEST_ARALIK = "konum_test_aralik_ms";
    private static final String TEST_SAGLAYICI = "konum_test_saglayici";

    /** Bu süreçte kayıt yapıldı mı (kayıt süreç ölse de sistemde kalır; yeniden kayıt zararsız ve idempotent). */
    private static boolean kayitli;

    static boolean acik(SharedPreferences p) {
        return "1".equals(p.getString(ACIK, null));
    }

    static boolean onPlanIzni(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Android 10+ ayrı arka plan izni; 8–9'da ön plan izni arka planı da kapsar. */
    static boolean arkaPlanIzni(Context c) {
        if (Build.VERSION.SDK_INT < 29) return onPlanIzni(c);
        return onPlanIzni(c) && c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    static boolean servisAcik(Context c) {
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm == null) return false;
        if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
        for (String p : lm.getProviders(true)) if (!LocationManager.PASSIVE_PROVIDER.equals(p)) return true;
        return false;
    }

    /** {"acik","onPlan","arkaPlan","arkaPlanAyri","ayarSayfasi","servis","hassas","son","degisim"} */
    static String durumJson(Context c) {
        SharedPreferences p = Ayar.p(c);
        return new JsonYazici().nesne().a("acik", acik(p)).a("onPlan", onPlanIzni(c)).a("arkaPlan", arkaPlanIzni(c))
                .a("arkaPlanAyri", Build.VERSION.SDK_INT >= 29).a("ayarSayfasi", Build.VERSION.SDK_INT >= 30)
                .a("servis", servisAcik(c))
                .a("hassas", c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED)
                .a("son", sayi(p, SON)).a("degisim", sayi(p, DEGISIM)).nesneBitir().toString();
    }

    private static long sayi(SharedPreferences p, String k) {
        try {
            return Long.parseLong(p.getString(k, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static PendingIntent niyet(Context c, int kod) {
        Intent i = new Intent(c, KonumAlici.class).setAction(EYLEM);
        // Mutable zorunlu: LocationManager konumu niyete ek (extra) olarak koyar. Niyet açık (explicit) ve dışa kapalı
        // bir alıcıya gider.
        int bayrak = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
        return PendingIntent.getBroadcast(c, kod, i, bayrak);
    }

    /** Ayara ve izne göre seyrek konum isteğini kurar ya da kaldırır. Planlayıcı iş parçacığından çağrılır. */
    @SuppressLint("MissingPermission") // onPlanIzni ile denetlendi; SecurityException yakalanır
    static synchronized void kaydet(Context c) {
        SharedPreferences p = Ayar.p(c);
        if (!acik(p) || !onPlanIzni(c)) {
            kaldir(c);
            return;
        }
        if (kayitli) return;
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm == null) return;
        long aralik = ARALIK_MS;
        if (BuildConfig.DEBUG) aralik = Math.max(5000L, sayi(p, TEST_ARALIK) > 0 ? sayi(p, TEST_ARALIK) : aralik);
        String etkin = etkinSaglayici(lm);
        // Emülatörde Wi-Fi/baz konumu yok; yalnız debug derlemesinde denemek için sağlayıcı zorlanabilir.
        if (BuildConfig.DEBUG && p.getString(TEST_SAGLAYICI, null) != null) etkin = p.getString(TEST_SAGLAYICI, null);
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, new LocationRequest.Builder(
                        Math.min(aralik, EN_KISA_ARALIK_MS)).setMinUpdateDistanceMeters(EN_AZ_MESAFE_M).build(), niyet(c, 1));
                if (etkin != null) {
                    lm.requestLocationUpdates(etkin, new LocationRequest.Builder(aralik)
                            .setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY)
                            .setMinUpdateIntervalMillis(Math.min(aralik, EN_KISA_ARALIK_MS))
                            .setMinUpdateDistanceMeters(EN_AZ_MESAFE_M).build(), niyet(c, 2));
                }
            } else {
                lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, Math.min(aralik, EN_KISA_ARALIK_MS),
                        EN_AZ_MESAFE_M, niyet(c, 1));
                if (etkin != null) lm.requestLocationUpdates(etkin, aralik, EN_AZ_MESAFE_M, niyet(c, 2));
            }
            kayitli = true;
            if (BuildConfig.DEBUG) Log.i(TAG, "Konum takibi kuruldu: pasif + " + etkin + ", aralık " + aralik / 1000
                    + " sn, arkaPlanİzni=" + arkaPlanIzni(c));
        } catch (SecurityException | IllegalArgumentException e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Konum takibi kurulamadı: " + e);
            kaldir(c);
        }
    }

    /**
     * Seyrek etkin istek için sağlayıcı: Android 12+'da platformun birleşik (fused) sağlayıcısı varsa o (dengeli güç:
     * çoğunlukla Wi-Fi/baz istasyonu, gerekirse GPS; aralık 30 dk olduğu için maliyet küçük); yoksa açık ağ sağlayıcısı;
     * o da yoksa GPS (Google servisleri olmayan cihazlar; GPS düzeltmeler arasında kapanır).
     */
    private static String etkinSaglayici(LocationManager lm) {
        if (Build.VERSION.SDK_INT >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER)) {
            return LocationManager.FUSED_PROVIDER;
        }
        List<String> hepsi = lm.getAllProviders();
        if (hepsi.contains(LocationManager.NETWORK_PROVIDER) && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            return LocationManager.NETWORK_PROVIDER;
        }
        return hepsi.contains(LocationManager.GPS_PROVIDER) ? LocationManager.GPS_PROVIDER : null;
    }

    static synchronized void kaldir(Context c) {
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm != null) {
            for (int kod = 1; kod <= 2; kod++) {
                try {
                    lm.removeUpdates(niyet(c, kod));
                } catch (RuntimeException e) {
                    // yok say
                }
            }
        }
        if (BuildConfig.DEBUG && kayitli) Log.i(TAG, "Konum takibi kaldırıldı");
        kayitli = false;
    }

    /**
     * Konumu ilçe kararına uygular; değiştiyse "ilce" ayarını yazar. Yeniden planlama çağıranın işidir.
     * @return ilçe değişti mi
     */
    @SuppressLint("ApplySharedPref") // planlayıcı iş parçacığında; hemen ardından okunacak (calis), commit bilinçli
    static synchronized boolean uygula(Context c, Location l, boolean zorla, String kaynak) {
        SharedPreferences p = Ayar.p(c);
        if (l == null || !acik(p)) return false;
        long simdi = System.currentTimeMillis();
        String mevcut = Ayar.ilce(p);
        IlceTakibi.Karar k = Uygulama.servis().takipKarari(mevcut, l.getLatitude(), l.getLongitude(),
                l.hasAccuracy() ? l.getAccuracy() : 0, zorla);
        SharedPreferences.Editor e = p.edit().putString(SON, Long.toString(simdi))
                .putString(SON_FIX, Long.toString(l.getTime()));
        boolean degisti = k.ilce.isPresent();
        if (degisti) e.putString("ilce", k.ilce.get().id).putString(DEGISIM, Long.toString(simdi));
        e.commit();
        // Konumun kendisi kayda yazılmaz; yalnız karar.
        if (BuildConfig.DEBUG) Log.i(TAG, "Konum (" + kaynak + ", " + l.getProvider() + ", ±" + Math.round(l.getAccuracy())
                + " m, " + yasMs(l) / 1000 + " sn önce): " + mevcut + " → " + k);
        return degisti;
    }

    private static long yasMs(Location l) {
        return (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000L;
    }

    /**
     * Fırsatçı denetim: sistemin bildiği en taze son konum ({@link #SON_BILINEN_EN_ESKI_MS} içinde ve daha önce
     * işlenmemişse) uygulanır. Donanım açmaz. @return ilçe değişti mi
     */
    @SuppressLint("MissingPermission")
    static boolean sonBilineniUygula(Context c) {
        SharedPreferences p = Ayar.p(c);
        if (!acik(p) || !onPlanIzni(c)) return false;
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm == null) return false;
        Location en = null;
        for (String s : lm.getAllProviders()) {
            Location l;
            try {
                l = lm.getLastKnownLocation(s);
            } catch (SecurityException | IllegalArgumentException e) {
                l = null;
            }
            if (l != null && yasMs(l) < SON_BILINEN_EN_ESKI_MS && (en == null || yasMs(l) < yasMs(en))) en = l;
        }
        if (en == null || en.getTime() <= sayi(p, SON_FIX)) return false;
        return uygula(c, en, false, "son-bilinen");
    }
}
