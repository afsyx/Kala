package org.ezancr.app;

import android.app.Activity;
import android.content.Context;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;
import android.view.Display;
import android.view.Surface;

import org.ezancr.app.core.JsonYazici;
import org.ezancr.app.core.Kible;


/**
 * Kıble pusulasının sensör katmanı. Hesap çekirdekte ({@link Kible}).
 *
 * <ul>
 *   <li>Sensör: TYPE_ROTATION_VECTOR tercih edilir; yoksa TYPE_ACCELEROMETER + TYPE_MAGNETIC_FIELD. Manyetometre hiç
 *       yoksa pusula açılmaz ("yok"), arayüz yalnız kıble açısını gösterir.</li>
 *   <li>Ekran yönüne göre koordinat eşleme (remapCoordinateSystem), Manyetik → Coğrafi Kuzey için
 *       GeomagneticField sapması.</li>
 *   <li>Doğruluk (SENSOR_STATUS_*) ve alan şiddeti (µT) izlenir: kalibrasyon / parazit göstergesi.</li>
 *   <li>Dinleyici yalnız Kıble sekmesi açıkken ve uygulama öndeyken kayıtlıdır. {@link #durdur()} ve
 *       {@link #duraklat()} unregisterListener çağırır; {@link #devam()} istenmişse yeniden kaydeder.</li>
 *   <li>Örnekleme 25 Hz (40 ms); JS'e en çok 25 Hz ve yalnız değer değişince gönderilir.</li>
 * </ul>
 * Tüm genel yöntemler ana iş parçacığında çağrılır; sensör olayları ayrı bir iş parçacığında işlenir.
 */
final class KiblePusulasi implements SensorEventListener, Runnable {

    interface Cikis {
        /** JSON: {"yon","hizali","dogruluk","kalibrasyon","parazit","alan","egik"}. Herhangi bir iş parçacığından. */
        void veri(String json);
    }

    private static final String TAG = "EzanKible";
    /** Yön sensörleri: 25 Hz. */
    private static final int ORNEK_US = 40_000;
    /** Yalnız alan şiddeti için (dönüş vektörü kipinde manyetometre): 5 Hz. */
    private static final int ALAN_US = 200_000;
    /** JS'e gönderim aralığı alt sınırı. */
    private static final long GONDER_MS = 40;
    /** Bundan küçük yön değişimi gönderilmez. */
    private static final double YON_ESIK = 0.2;
    /** Telefonun ekran normali yataydan bu kadar eğikse (cos) "yere paralel tutun" ipucu. */
    private static final float EGIK_COS = 0.5f; // 60°
    private static final long TITRESIM_ARALIK_MS = 1500;

    static final String SENSOR_DONUS = "donus";
    static final String SENSOR_IVME = "ivme-manyetik";
    static final String SENSOR_YOK = "yok";

    private final Activity activity;
    private final Cikis cikis;
    private final SensorManager sm;
    private HandlerThread is;
    private Handler isHandler;

    // Ana iş parçacığı durumu
    private boolean istendi;
    private boolean kayitli;
    private volatile String kip = SENSOR_YOK;

    // Sensör iş parçacığı durumu
    private volatile double kible;
    private volatile float sapma;
    private final float[] r = new float[9];
    private final float[] rEkran = new float[9];
    private final float[] yonelim = new float[3];
    private final float[] vektor = new float[4];
    private final float[] yercekimi = new float[3];
    private final float[] alan = new float[3];
    private boolean yercekimiVar;
    private boolean alanVar;
    private final Kible.Yumusatici yumusatici = new Kible.Yumusatici(0.25);
    private final Kible.Hizalama hizalama = new Kible.Hizalama();
    private final Kible.Parazit parazit = new Kible.Parazit();
    private double alanSiddeti = Double.NaN;
    private int alanDogruluk = SensorManager.SENSOR_STATUS_ACCURACY_HIGH;
    private int donusDogruluk = SensorManager.SENSOR_STATUS_ACCURACY_HIGH;
    private boolean egik;
    private long sonGonderim;
    private double sonYon = Double.NaN;
    private String sonBayrak = "";
    private long sonTitresim;

    KiblePusulasi(Activity activity, Cikis cikis) {
        this.activity = activity;
        this.cikis = cikis;
        this.sm = (SensorManager) activity.getSystemService(Context.SENSOR_SERVICE);
    }

    /** Bu cihazda kullanılacak sensör kipi (debug derlemede "kible_sensor" ayarıyla zorlanabilir: test için). */
    String kipSec() {
        if (sm == null) return SENSOR_YOK;
        boolean manyetik = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null;
        boolean donus = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null;
        boolean ivme = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null;
        String zorla = BuildConfig.DEBUG ? Ayar.p(activity).getString("kible_sensor", "") : "";
        if (SENSOR_YOK.equals(zorla)) return SENSOR_YOK;
        if (SENSOR_IVME.equals(zorla) && manyetik && ivme) return SENSOR_IVME;
        // Dönüş vektörü manyetometre olmadan kuzeyi bilemez; manyetometre yoksa pusula yok.
        if (!manyetik) return SENSOR_YOK;
        if (donus) return SENSOR_DONUS;
        if (ivme) return SENSOR_IVME;
        return SENSOR_YOK;
    }

    private boolean duraklatildi;
    private boolean kapatildi;

    /** Konum hesabı köprüde, sensör kaydı ve yaşam döngüsü ana iş parçacığında çalışır. */
    String baslat(double enlem, double boylam) {
        double aci = Kible.kibleAcisi(enlem, boylam);
        float manyetikSapma = new GeomagneticField((float) enlem, (float) boylam, 0f,
                System.currentTimeMillis()).getDeclination();
        String sensor = kipSec();
        activity.runOnUiThread(() -> {
            if (kapatildi) return;
            kible = aci;
            sapma = manyetikSapma;
            kip = sensor;
            istendi = true;
            if (!duraklatildi) kaydol();
        });
        return new JsonYazici().nesne().a("sensor", sensor).a("kible", yuvarla(aci, 10))
                .a("sapma", yuvarla(manyetikSapma, 10)).nesneBitir().toString();
    }

    /** Kıble sekmesinden çıkıldı: dinleyici kesin kapanır. */
    void durdur() {
        istendi = false;
        birak("durdur");
    }

    /** Uygulama arka plana gitti (onPause): dinleyici kapanır, istek hatırlanır. */
    void duraklat() {
        duraklatildi = true;
        birak("duraklat");
    }

    /** Uygulama öne geldi (onResume): sekme hâlâ açıksa dinleyici yeniden açılır. */
    void devam() {
        duraklatildi = false;
        if (istendi) kaydol();
    }

    /** Activity yok edilirken. */
    void kapat() {
        kapatildi = true;
        istendi = false;
        birak("kapat");
        if (is != null) {
            is.quitSafely();
            is = null;
            isHandler = null;
        }
    }

    private void kaydol() {
        if (kayitli || sm == null || SENSOR_YOK.equals(kip)) return;
        if (is == null) {
            is = new HandlerThread("kible-sensor");
            is.start();
            isHandler = new Handler(is.getLooper());
        }
        final Handler h = isHandler;
        h.post(this);
        Sensor mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        boolean ok;
        if (SENSOR_DONUS.equals(kip)) {
            ok = sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR), ORNEK_US, h);
            if (mag != null) sm.registerListener(this, mag, ALAN_US, h); // yalnız şiddet + doğruluk
        } else {
            ok = sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), ORNEK_US, h)
                    & sm.registerListener(this, mag, ORNEK_US, h);
        }
        kayitli = true;
        if (BuildConfig.DEBUG) Log.i(TAG, "Dinleyici kaydedildi (" + kip + ", ok=" + ok + ")");
    }

    private void birak(String neden) {
        if (sm != null && kayitli) {
            sm.unregisterListener(this);
            if (BuildConfig.DEBUG) Log.i(TAG, "Dinleyici kapatıldı (" + neden + ")");
        }
        kayitli = false;
    }

    // ---------------------------------------------------------------- Sensör iş parçacığı

    @Override
    public void run() {
        yumusatici.sifirla();
        hizalama.sifirla();
        parazit.sifirla();
        yercekimiVar = false;
        alanVar = false;
        alanSiddeti = Double.NaN;
        alanDogruluk = SensorManager.SENSOR_STATUS_ACCURACY_HIGH;
        donusDogruluk = SensorManager.SENSOR_STATUS_ACCURACY_HIGH;
        sonYon = Double.NaN;
        sonBayrak = "";
        sonGonderim = 0;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD) alanDogruluk = accuracy;
        else if (sensor.getType() == Sensor.TYPE_ROTATION_VECTOR) donusDogruluk = accuracy;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        switch (e.sensor.getType()) {
            case Sensor.TYPE_MAGNETIC_FIELD:
                System.arraycopy(e.values, 0, alan, 0, 3);
                alanVar = true;
                alanDogruluk = e.accuracy;
                alanSiddeti = Kible.Parazit.siddet(alan[0], alan[1], alan[2]);
                parazit.guncelle(alanSiddeti);
                if (SENSOR_IVME.equals(kip) && yercekimiVar) yonHesapla(false);
                else gonder(); // dönüş vektörü kipinde bayrak (parazit/doğruluk) değişmiş olabilir
                break;
            case Sensor.TYPE_ACCELEROMETER:
                if (!yercekimiVar) {
                    System.arraycopy(e.values, 0, yercekimi, 0, 3);
                    yercekimiVar = true;
                } else {
                    for (int i = 0; i < 3; i++) yercekimi[i] += 0.2f * (e.values[i] - yercekimi[i]);
                }
                if (alanVar) yonHesapla(false);
                break;
            case Sensor.TYPE_ROTATION_VECTOR:
                donusDogruluk = e.accuracy;
                // Bazı cihazlar 5 değer gönderir; eski sürümlerde getRotationMatrixFromVector 4'ten fazlasında hata verir.
                int n = Math.min(4, e.values.length);
                java.util.Arrays.fill(vektor, 0f);
                System.arraycopy(e.values, 0, vektor, 0, n);
                SensorManager.getRotationMatrixFromVector(r, n == 4 ? vektor : java.util.Arrays.copyOf(vektor, n));
                yonHesapla(true);
                break;
            default:
                break;
        }
    }

    private static final int[] EKSEN = {
        SensorManager.AXIS_X, SensorManager.AXIS_Y,
        SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X,
        SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y,
        SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X
    };

    private void yonHesapla(boolean matrisHazir) {
        if (!matrisHazir && !SensorManager.getRotationMatrix(r, null, yercekimi, alan)) return;
        // r[8]: cihaz z ekseni (ekran normali) ile dünya "yukarı" arasındaki açının kosinüsü.
        egik = r[8] < EGIK_COS;
        int rot = ekranDonusu() & 3;
        float[] m = r;
        if (rot != 0) {
            SensorManager.remapCoordinateSystem(r, EKSEN[rot * 2], EKSEN[rot * 2 + 1], rEkran);
            m = rEkran;
        }
        SensorManager.getOrientation(m, yonelim);
        double manyetik = Kible.normalize(Math.toDegrees(yonelim[0]));
        yumusatici.ekle(Kible.cografiYon(manyetik, sapma));
        gonder();
    }

    @SuppressWarnings("deprecation")
    private int ekranDonusu() {
        Display d = Build.VERSION.SDK_INT >= 30 ? activity.getDisplay()
                : activity.getWindowManager().getDefaultDisplay();
        return d == null ? Surface.ROTATION_0 : d.getRotation();
    }

    private void gonder() {
        double yon = yumusatici.deger();
        if (Double.isNaN(yon)) return;
        boolean hizali = hizalama.guncelle(yon, kible);
        int dogruluk = Math.min(alanDogruluk, donusDogruluk);
        // SENSOR_STATUS_NO_CONTACT (-1) pusula için anlamsız; yok say.
        boolean kalibrasyon = dogruluk >= 0 && dogruluk <= SensorManager.SENSOR_STATUS_ACCURACY_LOW;
        boolean paraz = parazit.var();
        String bayrak = (hizali ? "h" : "") + (kalibrasyon ? "k" : "") + (paraz ? "p" : "") + (egik ? "e" : "");
        long simdi = SystemClock.elapsedRealtime();
        boolean bayrakDegisti = !bayrak.equals(sonBayrak);
        if (!bayrakDegisti) {
            if (simdi - sonGonderim < GONDER_MS) return;
            if (!Double.isNaN(sonYon) && Math.abs(Kible.fark(yon, sonYon)) < YON_ESIK) return;
        }
        if (hizali && !sonBayrak.contains("h")) titret(simdi);
        sonBayrak = bayrak;
        sonYon = yon;
        sonGonderim = simdi;
        cikis.veri(new JsonYazici().nesne().a("yon", yuvarla(yon, 10)).a("hizali", hizali).a("dogruluk", dogruluk)
                .a("kalibrasyon", kalibrasyon).a("parazit", paraz)
                .a("alan", Double.isNaN(alanSiddeti) ? -1 : yuvarla(alanSiddeti, 1)).a("egik", egik)
                .nesneBitir().toString());
    }

    /** Hizalanınca kısa titreşim (ayar "kible_titresim" ≠ "0"; en çok 1,5 sn'de bir). */
    @SuppressWarnings("deprecation")
    private void titret(long simdi) {
        if (simdi - sonTitresim < TITRESIM_ARALIK_MS) return;
        if ("0".equals(Ayar.p(activity).getString("kible_titresim", "1"))) return;
        sonTitresim = simdi;
        Vibrator v;
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) activity.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            v = vm == null ? null : vm.getDefaultVibrator();
        } else {
            v = (Vibrator) activity.getSystemService(Context.VIBRATOR_SERVICE);
        }
        if (v == null || !v.hasVibrator()) return;
        try {
            v.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE));
        } catch (RuntimeException ex) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Titreşim verilemedi: " + ex);
        }
    }

    private static double yuvarla(double d, int bolen) {
        return Math.round(d * bolen) / (double) bolen;
    }
}
