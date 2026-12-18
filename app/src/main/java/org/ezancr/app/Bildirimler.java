package org.ezancr.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import org.ezancr.app.core.Planlayici;

import java.util.Arrays;

/**
 * Bildirim kanalları, vakit uyarıları ve kalıcı bildirim.
 *
 * <p>uyarı kanalları <b>sessizdir</b>; ses/titreşimi uygulama kendisi çalar ({@link Sesler}: Ses/Titreşim
 * türü normal bildirim kurallarına uyar, {@link AlarmServisi}: Alarm türü saat alarmı gibi). Kanal yalnız gösterimi
 * belirler: {@link #KANAL_BILDIRIM} (düşük önem, yalnız bildirim çubuğu) ya da {@link #KANAL_USTTEN} (yüksek önem,
 * üstten düşen; "Tam ekran" da bu kanalı ve tam ekran niyetini kullanır). Eski sesli/titreşimli/alarm
 * kanalları silinir. Kalıcı bildirim kanalı değişmedi.
 */
final class Bildirimler {
    private Bildirimler() {}

    private static final String TAG = "EzanBildirim";

    static final String KANAL_BILDIRIM = "uyari_bildirim";
    static final String KANAL_USTTEN = "uyari_ustten";
    static final String KANAL_KALICI = "kalici";
    /** Artık kullanılmayan kanallar. */
    private static final String[] ESKI_KANALLAR = {"uyari_sesli", "uyari_titresim", "uyari_sessiz", "uyari_alarm"};

    static final int ID_KALICI = 1;
    static final int ID_VAKIT = 100;
    static final int ID_ON = 200;

    static NotificationManager nm(Context c) {
        return c.getSystemService(NotificationManager.class);
    }

    private static NotificationChannel kanalKur(String id, String ad, int onem) {
        NotificationChannel k = new NotificationChannel(id, ad, onem);
        k.setDescription(ad);
        k.setSound(null, null);
        k.enableVibration(false);
        return k;
    }

    /** Kanalları oluşturur (idempotent; var olan kanalın kullanıcı ayarına dokunmaz), eski kanalları siler. */
    static void kanallar(Context c) {
        NotificationManager m = nm(c);
        for (String k : ESKI_KANALLAR) {
            if (m.getNotificationChannel(k) != null) m.deleteNotificationChannel(k);
        }
        String uAd = Dil.t(c, 56);
        NotificationChannel bildirim = kanalKur(KANAL_BILDIRIM, uAd, NotificationManager.IMPORTANCE_LOW);
        NotificationChannel ustten = kanalKur(KANAL_USTTEN, uAd, NotificationManager.IMPORTANCE_HIGH);
        ustten.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        NotificationChannel kalici = kanalKur(KANAL_KALICI, Dil.t(c, 80), NotificationManager.IMPORTANCE_LOW);
        kalici.setShowBadge(false);
        m.createNotificationChannels(Arrays.asList(bildirim, ustten, kalici));
    }

    /** Gösterime göre kanal. */
    static String kanal(String gosterim) {
        return Ayar.GOS_BILDIRIM.equals(gosterim) ? KANAL_BILDIRIM : KANAL_USTTEN;
    }

    /** Bildirim gösterilebilir mi (Android 13+ çalışma anı izni + kullanıcının uygulama bildirim anahtarı). */
    static boolean izinVar(Context c) {
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        return nm(c).areNotificationsEnabled();
    }

    static PendingIntent uygulamayiAc(Context c, int istek) {
        Intent i = new Intent(c, MainActivity.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return PendingIntent.getActivity(c, istek, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /**
     * Vakit uyarısı ya da ön uyarı (Ses türü Alarm değilken). Bildirim sessiz kanala gider; ses/titreşim
     * {@link Sesler#bildirimKarari} ile o anki zil modu / Rahatsız Etmeyin / görüşmeye göre çalınır. Ses türünde
     * çağıran {@link Sesler#kisaBekle} ile sesin bitmesini bekler. Gösterim "tam" ise tam ekran niyeti eklenir
     * (kilitliyken {@link AlarmEkrani}, açıkken üstten düşen).
     */
    static void uyari(Context c, Planlayici.Olay o, String ilceAdi, String gosterim, String ses, String sesUri) {
        if (!izinVar(c)) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Bildirim izni yok; uyarı gösterilemedi: " + o);
            return;
        }
        kanallar(c);
        String saat = String.format(java.util.Locale.ROOT, "%02d:%02d", o.vakitAni.getHour(), o.vakitAni.getMinute());
        boolean on = o.tur == Planlayici.Tur.ON_UYARI;
        String baslik = on ? o.vakit.ad + " vaktine " + o.dakika + " dakika" : o.vakit.ad + " vakti";
        String kanal = kanal(gosterim);
        int i = o.vakit.ordinal();
        int id = (on ? ID_ON : ID_VAKIT) + i;
        Notification.Builder b = new Notification.Builder(c, kanal)
                .setSmallIcon(R.drawable.ic_bildirim)
                .setContentTitle(baslik)
                .setContentText(saat + (ilceAdi == null ? "" : " · " + ilceAdi))
                .setWhen(o.vakitAni.toInstant().toEpochMilli())
                .setShowWhen(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(uygulamayiAc(c, 10 + i))
                // Kaydırıp silmek çalan kısa sesi hemen keser.
                .setDeleteIntent(PendingIntent.getBroadcast(c, 20 + i,
                        new Intent(c, OlayAlici.class).setAction(OlayAlici.EYLEM_SES_KES),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        if (on) b.setTimeoutAfter(o.dakika * 60_000L); // vakit girince ön uyarı kendiliğinden kalkar
        if (Ayar.GOS_TAM.equals(gosterim)) {
            Intent ekran = AlarmEkrani.niyet(c, o, ilceAdi, false, id);
            b.setCategory(Notification.CATEGORY_ALARM)
                    .setFullScreenIntent(PendingIntent.getActivity(c, 30 + i, ekran,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT), true);
        }
        NotificationManager m = nm(c);
        if (!on) m.cancel(ID_ON + i);
        // Dünden kalan aynı kimlikli bildirim varsa güncelleme sayılır: Android üstten düşürmeyebilir ve tam ekran
        // niyetini çalıştırmaz. Önce kaldırılır, uyarı yeni bildirim olarak gelir.
        m.cancel(id);
        m.notify(id, b.build());

        int k = Sesler.bildirimKarari(c, ses);
        if (BuildConfig.DEBUG) Log.i(TAG, "Uyarı gösterildi: " + o + " kanal=" + kanal + " gösterim=" + gosterim
                + " ses=" + ses + " → " + k);
        if (k == Sesler.KARAR_SES) Sesler.uyariSesi(c, sesUri);
        else if (k == Sesler.KARAR_TITRESIM) Sesler.titret(c);
    }

    /**
     * Kalıcı bildirim: sıradaki vakit + kalan süre. Geri sayımı sistem işletir (setUsesChronometer +
     * setChronometerCountDown); uygulama yalnız vakit geçişlerinde ve 00:00'da günceller. Ön plan servisi yok.
     *
     * @param v null → bildirimi kaldır
     */
    static void kalici(Context c, WidgetVerisi v) {
        NotificationManager m = nm(c);
        if (v == null || !v.ok) {
            m.cancel(ID_KALICI);
            return;
        }
        if (!izinVar(c)) return;
        kanallar(c);
        Notification n = new Notification.Builder(c, KANAL_KALICI)
                .setSmallIcon(R.drawable.ic_bildirim)
                .setContentTitle(v.siradakiAd + " " + v.siradakiSaat)
                .setContentText(v.ilceAdi + (v.yaklasik ? " · yaklaşık (takvim güncellenmeli)" : ""))
                .setWhen(v.hedefMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setLocalOnly(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(uygulamayiAc(c, 1))
                .build();
        m.notify(ID_KALICI, n);
    }
}
