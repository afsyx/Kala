package org.ezancr.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.PowerManager;
import android.util.Log;
import android.widget.RemoteViews;

import org.ezancr.app.core.Planlayici;
import org.ezancr.app.core.Renk;

import java.util.Locale;

/**
 * Ses türü "Alarm": telefonun saat alarmı gibi. Planlayıcının alarmı tetiklenince başlar; Kapat'a / ses
 * tuşuna basılana kadar, en çok {@link #EN_UZUN_MS} çalar.
 * <ul>
 *   <li>Ses alarm akışından ({@code USAGE_ALARM}, alarm ses seviyesi) döngüde çalar: zil sessiz/titreşimdeyken de
 *       duyulur. Rahatsız Etmeyin'de Android'in alarm kuralı geçerlidir (alarmlara izin yoksa sistem susturur; ek yol
 *       yok). İlk {@link #ACILMA_MS} ses yavaşça açılır. Görüşme sürerken ses çalınmaz (yalnız bildirim).
 *       Ses {@link Sesler}'den (seçilen → varsayılan bildirim sesi …). Titreşim yok.</li>
 *   <li>Ön plan servisi bildirimi Gösterim ayarının kanalında; Gösterim "Tam ekran" ise tam ekran niyetli
 *       ({@link AlarmEkrani}): kilitliyken tam ekran sayfa, açıkken üstte bildirim; ikisinde de büyük "Kapat".</li>
 *   <li>Ses tuşu (bildirim görünürken {@link MediaSession} ses sağlayıcısı, tam ekran sayfada tuş olayı) susturur.</li>
 *   <li>Yeni bir uyarı gelirse eskisinin yerini alır (aynı servis, aynı bildirim kimliği).</li>
 * </ul>
 * Servis başlatılamazsa (Android'in arka plan kısıtı) uyarı sesli bildirim olarak gösterilir.
 */
public final class AlarmServisi extends Service implements Runnable, Handler.Callback {
    private static final String TAG = "EzanAlarm";

    static final String EYLEM_CAL = "org.ezancr.app.action.ALARM_CAL";
    static final String EYLEM_KAPAT = "org.ezancr.app.action.ALARM_KAPAT";
    static final String EK_VAKIT = "vakit", EK_AN = "vakitAni", EK_DAKIKA = "dakika", EK_ILCE = "ilce";
    static final String EK_GOSTERIM = "gosterim", EK_SES_URI = "sesUri", EK_ALARM_DK = "alarmDk";

    /** Kapatılmazsa en fazla bu süre sonra kendiliğinden susar (10 dk). */
    static final long EN_UZUN_MS = Ayar.ALARM_DK_EN_COK * 60_000L;
    /** Ses bu sürede en kısıktan tam seviyeye yavaşça açılır (ani patlama yok). */
    static final long ACILMA_MS = 5_000L;
    static final int ID = 300;

    /** Çalan alarm (yoksa null); tam ekran sayfa bununla eşzamanlanır. Yalnız ana iş parçacığında. */
    static AlarmServisi calan;
    /** Tam ekran sayfanın kapanma geri çağrısı (alarm susunca sayfa da kapanır). */
    static Runnable ekranKapat;

    private final Handler ana = new Handler(Looper.getMainLooper(), this);
    private MediaPlayer calar;
    private long calmaBasi;
    private int sonAdim = -1;
    private MediaSession oturum;
    private AudioFocusRequest odak;
    private PowerManager.WakeLock uyanik;
    private Intent veri;
    private int aktifDk = Ayar.ALARM_DK_VARSAYILAN;

    @Override
    public boolean handleMessage(Message msg) {
        durdur("sure");
        return true;
    }

    /** Açılma: oynatıcı sesini {@link #ACILMA_MS} boyunca karesel artırır. */
    @Override
    public void run() {
        if (calar == null) return;
        float t = Math.min(1f, (android.os.SystemClock.uptimeMillis() - calmaBasi) / (float) ACILMA_MS);
        float v = 0.02f + 0.98f * t * t;
        try {
            calar.setVolume(v, v);
        } catch (IllegalStateException e) {
            return;
        }
        if (BuildConfig.DEBUG) {
            int adim = (int) (t * 5);
            if (adim != sonAdim) {
                sonAdim = adim;
                Log.i(TAG, String.format(Locale.ROOT, "Açılma: ses %%%.0f", v * 100));
            }
        }
        if (t < 1f) ana.postDelayed(this, 100);
    }

    /** Planlayıcıdan (arka plan iş parçacığı): alarmı başlatır; olmazsa sesli bildirime düşer. */
    static void baslat(Context c, Planlayici.Olay o, String ilceAdi, String gosterim, String sesUri, int alarmDk) {
        int dk = Math.max(Ayar.ALARM_DK_EN_AZ, Math.min(Ayar.ALARM_DK_EN_COK, alarmDk));
        Intent i = new Intent(c, AlarmServisi.class).setAction(EYLEM_CAL)
                .putExtra(EK_VAKIT, o.vakit.ordinal())
                .putExtra(EK_AN, o.vakitAni.toInstant().toEpochMilli())
                .putExtra("bolge", o.vakitAni.getZone().getId())
                .putExtra(EK_DAKIKA, o.tur == Planlayici.Tur.ON_UYARI ? o.dakika : 0)
                .putExtra(EK_ILCE, ilceAdi)
                .putExtra(EK_GOSTERIM, gosterim)
                .putExtra(EK_SES_URI, sesUri)
                .putExtra(EK_ALARM_DK, dk);
        try {
            c.startForegroundService(i);
        } catch (RuntimeException e) { // ForegroundServiceStartNotAllowedException (IllegalStateException), güvenlik
            if (BuildConfig.DEBUG) Log.w(TAG, "Alarm servisi başlatılamadı; sesli bildirim gösteriliyor", e);
            Bildirimler.uyari(c, o, ilceAdi, gosterim, Ayar.SES_SES, null);
        }
    }

    // ---------------------------------------------------------------- Metinler (bildirim + tam ekran sayfa ortak)

    static String vakitAdi(Intent i) {
        int v = i.getIntExtra(EK_VAKIT, 0);
        return org.ezancr.app.core.Vakit.values()[Math.max(0, Math.min(5, v))].ad;
    }

    static String saat(Intent i) {
        String bolge = i.getStringExtra("bolge");
        java.time.ZoneId z = bolge != null && !bolge.isEmpty() ? java.time.ZoneId.of(bolge) : java.time.ZoneId.systemDefault();
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(i.getLongExtra(EK_AN, 0)).atZone(z);
        return String.format(Locale.ROOT, "%02d:%02d", t.getHour(), t.getMinute());
    }

    /** "12 dk kaldı" / "Vakit girdi" (ön uyarıda kalan süre o anki saate göre, en az 1 dk). */
    static String durum(Context c, Intent i) {
        if (i.getIntExtra(EK_DAKIKA, 0) <= 0) return Dil.t(c, 29);
        long kalan = i.getLongExtra(EK_AN, 0) - System.currentTimeMillis();
        if (kalan <= 0) return Dil.t(c, 29);
        long dk = Math.max(1, (kalan + 30_000) / 60_000);
        if (dk < 60) return Dil.t(c, 30, dk);
        String s = (dk / 60) + " " + Dil.t(c, 26) + (dk % 60 == 0 ? "" : " " + (dk % 60) + " " + Dil.t(c, 27));
        return s;
    }

    // ---------------------------------------------------------------- Servis

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null || EYLEM_KAPAT.equals(i.getAction())) {
            durdur("bildirimdeki Kapat");
            return START_NOT_STICKY;
        }
        veri = i;
        try {
            onPlan(bildirim(i));
        } catch (RuntimeException e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Ön plana alınamadı; sesli bildirime düşülüyor", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        calan = this;
        aktifDk = Math.max(Ayar.ALARM_DK_EN_AZ, Math.min(Ayar.ALARM_DK_EN_COK,
                i.getIntExtra(EK_ALARM_DK, Ayar.ALARM_DK_VARSAYILAN)));
        long sureMs = aktifDk * 60_000L;
        cal(i.getStringExtra(EK_SES_URI), sureMs);
        ana.removeMessages(1);
        ana.sendEmptyMessageDelayed(1, sureMs);
        if (BuildConfig.DEBUG) Log.i(TAG, "Alarm çalıyor (" + aktifDk + " dk): " + vakitAdi(i) + " " + saat(i) + " · " + durum(this, i));
        return START_NOT_STICKY;
    }

    private void onPlan(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(ID, n);
        }
    }

    /** Sesi ve ses tuşu yakalayıcısını (yeniden) başlatır. Önceki uyarı varsa yerini alır. */
    private void cal(String sesUri, long sureMs) {
        sesiBirak();
        if (uyanik == null) {
            uyanik = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kala:alarm");
            uyanik.setReferenceCounted(false);
        }
        uyanik.acquire(sureMs + 10_000L);

        AudioManager am = getSystemService(AudioManager.class);
        if (Sesler.gorusmede(am)) {
            if (BuildConfig.DEBUG) Log.i(TAG, "Görüşme sürüyor: alarm sesi çalınmadı (yalnız bildirim)");
        } else {
            odak = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(Sesler.alarmAkisi()).build();
            am.requestAudioFocus(odak);
            calar = Sesler.hazirla(this, sesUri, true, true);
            if (calar != null) {
                calar.setVolume(0.02f, 0.02f);
                calmaBasi = android.os.SystemClock.uptimeMillis();
                sonAdim = -1;
                calar.start();
                ana.post(this);
            } else if (BuildConfig.DEBUG) {
                Log.w(TAG, "Hiçbir ses çalınamadı (yalnız bildirim)");
            }
        }

        // Ses tuşu: etkin ve "çalıyor" durumdaki uzak ses sağlayıcılı oturum, ses tuşlarını bu uygulamaya yönlendirir.
        oturum = new MediaSession(this, "kala-alarm");
        // Geri çağrı nesnesi olmadan MediaSession ses ayarı iletilerini işlemez (VolumeProvider çağrılmaz).
        oturum.setCallback(new MediaSession.Callback() { }, ana);
        // Mutlak denetimli (5/10): ilk basışta sistem yalnız ses panelini açabilir; sonraki her ayar susturur.
        oturum.setPlaybackToRemote(new VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE, 10, 5) {
            @Override public void onAdjustVolume(int yon) { ana.sendEmptyMessage(1); }
            @Override public void onSetVolumeTo(int deger) { ana.sendEmptyMessage(1); }
        });
        oturum.setPlaybackState(new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build());
        oturum.setActive(true);
    }

    private void sesiBirak() {
        ana.removeCallbacks(this);
        if (calar != null) {
            try {
                calar.stop();
            } catch (IllegalStateException e) {
                // zaten durmuş
            }
            calar.release();
            calar = null;
        }
        if (oturum != null) {
            oturum.setActive(false);
            oturum.release();
            oturum = null;
        }
        if (odak != null) {
            getSystemService(AudioManager.class).abandonAudioFocusRequest(odak);
            odak = null;
        }
    }

    private void temizle() {
        ana.removeMessages(1);
        sesiBirak();
        if (uyanik != null && uyanik.isHeld()) uyanik.release();
        if (calan == this) calan = null;
    }

    /** Sesi keser, bildirimi ve tam ekran sayfayı kaldırır, servisi bitirir. */
    void durdur(String neden) {
        if (BuildConfig.DEBUG) Log.i(TAG, "Alarm durdu: " + neden);
        temizle();
        Runnable k = ekranKapat;
        if (k != null) k.run();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        temizle();
        super.onDestroy();
    }

    /** Tam ekran sayfadan / bildirimden: çalan alarmı kapatır. */
    static void kapat(Context c, String neden) {
        AlarmServisi s = calan;
        if (s != null) {
            s.durdur(neden);
        } else {
            c.stopService(new Intent(c, AlarmServisi.class));
        }
    }

    static Intent sonVeri() {
        AlarmServisi s = calan;
        return s == null ? null : s.veri;
    }

    // ---------------------------------------------------------------- Bildirim

    private Notification bildirim(Intent i) {
        Bildirimler.kanallar(this);
        String gosterim = i.getStringExtra(EK_GOSTERIM);
        if (gosterim == null) gosterim = Ayar.GOS_USTTEN;
        // Başlık kısa (vakit adı; dar üst bildirimde kesilmesin), ayrıntı ikinci satırda.
        String baslik = vakitAdi(i);
        String ilce = i.getStringExtra(EK_ILCE);
        String metin = durum(this, i) + " · " + saat(i) + (ilce == null ? "" : " · " + ilce);

        Intent ekran = new Intent(this, AlarmEkrani.class).putExtras(i).putExtra(AlarmEkrani.EK_ALARM, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent tam = PendingIntent.getActivity(this, 0, ekran,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent kapat = PendingIntent.getService(this, 1,
                new Intent(this, AlarmServisi.class).setAction(EYLEM_KAPAT),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        // Büyük "Kapat": özel içerik görünümü (bildirim çekmecesinde ve üstte açılan bildirimde aynı).
        int[] r = Renk.palet(Ayar.p(this).getString("renk", "yesil"));
        boolean koyu = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        RemoteViews v = new RemoteViews(getPackageName(), R.layout.alarm_bildirim);
        v.setTextViewText(R.id.alarm_baslik, baslik);
        v.setTextViewText(R.id.alarm_metin, metin);
        v.setInt(R.id.alarm_kapat_zemin, "setColorFilter", 0xFF000000 | (koyu ? r[1] : r[0]));
        v.setTextColor(R.id.alarm_kapat_yazi, 0xFF000000 | (koyu ? r[9] : r[8]));
        v.setOnClickPendingIntent(R.id.alarm_kapat, kapat);

        Notification.Builder b = new Notification.Builder(this, Bildirimler.kanal(gosterim))
                .setSmallIcon(R.drawable.ic_bildirim)
                .setContentTitle(baslik)
                .setContentText(metin)
                .setCustomContentView(v)
                .setCustomHeadsUpContentView(v)
                .setCustomBigContentView(v)
                .setStyle(new Notification.DecoratedCustomViewStyle())
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setShowWhen(false)
                .setLocalOnly(true)
                .setContentIntent(tam)
                .setDeleteIntent(kapat);
        if (Ayar.GOS_TAM.equals(gosterim)) b.setFullScreenIntent(tam, true);
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    /** Android 14+: tam ekran bildirimi izni (kullanıcı kapatabilir). Eski sürümlerde her zaman var. */
    static boolean tamEkranIzni(Context c) {
        return Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }
}
