package org.ezancr.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import org.ezancr.app.core.Ilce;
import org.ezancr.app.core.Planlayici;
import org.ezancr.app.core.VakitServisi;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tek planlayıcı. Her çağrıda:
 * <ol>
 *   <li>(alarmla gelindiyse) planlanan anın uyarılarını gösterir — çok geç kaldıysa göstermez;</li>
 *   <li>widget'ları ve açıksa kalıcı bildirimi yeniden kurar;</li>
 *   <li>şu andan kesin büyük <b>tek</b> sonraki olayı tek bir alarm olarak kurar (aynı {@link PendingIntent}:
 *       {@code FLAG_IMMUTABLE | FLAG_UPDATE_CURRENT}, istek kodu sabit → önceki alarmın yerini alır; plan yoksa
 *       iptal edilir). İdempotenttir: kaç kez çağrılırsa çağrılsın en fazla bir alarm vardır.</li>
 * </ol>
 * Kesin alarm: {@code setExactAndAllowWhileIdle}. Yalnız Ses türü "Alarm" iken ve plan bir uyarı içeriyorsa
 * {@code setAlarmClock} (kullanıcı alarm tarzı uyarı istedi; durum çubuğundaki alarm simgesi yalnız o zaman).
 * Her planlamadan önce {@code canScheduleExactAlarms()}; izin yoksa çökmez, {@code setAndAllowWhileIdle} ile kesin
 * olmayan yedek kurar (Ayarlar'da uyarı gösterilir). Alarm modunda uyarı {@link AlarmServisi} ile çalar.
 *
 * <p>Bütün iş tek bir arka plan iş parçacığında sırayla yapılır (alıcılar {@code goAsync} ile bekler).
 */
final class Zamanlayici {
    private Zamanlayici() {}

    static final String TAG = "EzanPlan";
    static final String EYLEM_OLAY = "org.ezancr.app.action.OLAY";
    static final String EK_AN = "an";

    private static final ExecutorService IS = Executors.newSingleThreadExecutor();

    /** Arka planda yeniden planla + yenile. */
    static void tazele(Context c, String neden) {
        tazele(c, neden, -1, null);
    }

    /**
     * @param tetiklenen alarmın planlandığı an (ms); alarm dışı çağrılarda -1
     * @param bitir alıcının goAsync sonucu (iş bitince finish edilir) ya da null
     */
    static void tazele(Context c, String neden, long tetiklenen, BroadcastReceiver.PendingResult bitir) {
        sirayaAl(c, neden, tetiklenen, null, false, false, bitir, null);
    }

    /** Widget dakikalık yenilemesi: yalnız widget'ları yeniden çizer, planlayıcıya dokunmaz. */
    static void dakika(Context c, BroadcastReceiver.PendingResult bitir) {
        sirayaAl(c, DakikaAlici.EYLEM, -1, null, false, false, bitir, null);
    }

    /** Konuma göre kullanım: gelen konumu uygular; ilçe değiştiyse widget/bildirim/alarm yeni ilçeye göre kurulur. */
    static void konum(Context c, android.location.Location l, BroadcastReceiver.PendingResult bitir) {
        sirayaAl(c, null, -1, l, false, false, bitir, null);
    }

    /** Ön plandan (uygulama açıkken) alınan güncel konum: uygula, değiştiyse yeniden kur. Sonuç: değişti mi. */
    static void konumOnPlan(Context c, android.location.Location l, boolean zorla, java.util.function.Consumer<Boolean> sonuc) {
        sirayaAl(c, null, -1, l, true, zorla, null, sonuc);
    }

    private static void sirayaAl(Context c, String neden, long tetiklenen, android.location.Location l,
                                 boolean onPlan, boolean zorla, BroadcastReceiver.PendingResult bitir,
                                 java.util.function.Consumer<Boolean> sonuc) {
        final Context ac = c.getApplicationContext();
        IS.execute(() -> {
            boolean degisti = false;
            try {
                if (DakikaAlici.EYLEM.equals(neden)) {
                    Uygulama.baslat(ac);
                    Widgetlar.hepsiniGuncelle(ac, WidgetVerisi.hesapla(Uygulama.servis(), Ayar.ilce(Ayar.p(ac)), Instant.now()));
                } else if (neden != null) {
                    calis(ac, neden, tetiklenen);
                } else {
                    Uygulama.baslat(ac);
                    if (!onPlan && !KonumTakibi.acik(Ayar.p(ac))) {
                        KonumTakibi.kaldir(ac);
                    } else {
                        degisti = KonumTakibi.uygula(ac, l, zorla, onPlan ? (zorla ? "açılış-zorla" : "ön-plan") : "teslim");
                        if (degisti) calis(ac, "konum", -1);
                    }
                }
            } catch (RuntimeException e) {
                if (neden != null) hata(ac, "planlama/" + neden, e);
                else if (BuildConfig.DEBUG) Log.e(TAG, "Konum işleme hatası", e);
            } finally {
                // Ses türü uyarı (en çok 3 sn) bitene kadar yayın açık kalır: süreç sesi kesmeden sonlanmasın.
                if (tetiklenen > 0) Sesler.kisaBekle(Sesler.KISA_MS + 1_000);
                if (bitir != null) bitir.finish();
                if (sonuc != null) sonuc.accept(degisti);
            }
        });
    }

    private static boolean uyariMi(Planlayici.Olay o) {
        return o.tur == Planlayici.Tur.VAKIT_UYARISI || o.tur == Planlayici.Tur.ON_UYARI;
    }

    static boolean kesinIzin(Context c) {
        return Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private static PendingIntent alarmNiyeti(Context c, long an) {
        Intent i = new Intent(c, OlayAlici.class).setAction(EYLEM_OLAY).putExtra(EK_AN, an);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void calis(Context c, String neden, long tetiklenen) {
        long t0 = System.nanoTime();
        Uygulama.baslat(c);
        VakitServisi s = Uygulama.servis();
        SharedPreferences p = Ayar.p(c);
        // 0) Konuma göre kullanım: kaydı kur/kaldır; planlayıcı zaten uyanmışken son bilinen konuma bak (ek uyanma yok).
        try {
            KonumTakibi.kaydet(c);
            if (!"konum".equals(neden)) KonumTakibi.sonBilineniUygula(c);
        } catch (RuntimeException e) {
            hata(c, "konum", e);
        }
        String ilceId = Ayar.ilce(p);
        Instant simdi = Instant.now();
        Planlayici.Ayarlar a = Ayar.uyarilar(p);
        Optional<Ilce> ilce = ilceId == null ? Optional.<Ilce>empty() : s.kaynak().bul(ilceId);
        String ilceAdi = ilce.isPresent() ? ilce.get().ad + ", " + ilce.get().il : null;

        // 1) Alarm anının uyarıları.
        if (tetiklenen > 0) try {
            Instant t = Instant.ofEpochMilli(tetiklenen);
            List<Planlayici.Olay> olaylar = Planlayici.olaylar(s.kaynak(), ilceId, t, a, s.bolge(ilceId));
            boolean goster = Planlayici.uyariGosterilsinMi(t, simdi);
            if (BuildConfig.DEBUG) Log.i(TAG, "Alarm: planlanan=" + yaz(t) + " gecikme=" + (simdi.toEpochMilli() - tetiklenen)
                    + " ms olaylar=" + olaylar + (goster ? "" : " (çok geç/erken: uyarı gösterilmedi)"));
            if (goster) {
                Planlayici.Olay alarm = null;
                for (Planlayici.Olay o : olaylar) {
                    if (!uyariMi(o)) continue;
                    int vi = o.vakit.ordinal();
                    boolean on = o.tur == Planlayici.Tur.ON_UYARI;
                    if (Ayar.alarmModu(p, vi, on)) {
                        if (alarm == null || (alarm.tur == Planlayici.Tur.ON_UYARI
                                && o.tur == Planlayici.Tur.VAKIT_UYARISI)) alarm = o;
                    }
                }
                boolean sesVerildi = alarm != null;
                for (Planlayici.Olay o : olaylar) {
                    if (!uyariMi(o) || o == alarm) continue;
                    int vi = o.vakit.ordinal();
                    boolean on = o.tur == Planlayici.Tur.ON_UYARI;
                    String ses = Ayar.ses(p, vi, on);
                    String gosterim = Ayar.gosterim(p, vi, on);
                    if (Ayar.SES_ALARM.equals(ses)) ses = Ayar.SES_SESSIZ; // aynı anda ikinci alarm bildirim olarak
                    Bildirimler.uyari(c, o, ilceAdi, gosterim, sesVerildi ? Ayar.SES_SESSIZ : ses,
                            Ayar.sesDosya(p, vi, on, false));
                    if (!Ayar.SES_SESSIZ.equals(ses)) sesVerildi = true;
                }
                if (alarm != null) {
                    int vi = alarm.vakit.ordinal();
                    boolean on = alarm.tur == Planlayici.Tur.ON_UYARI;
                    String gosterim = Ayar.gosterim(p, vi, on);
                    String sesUri = Ayar.sesDosya(p, vi, on, true);
                    int alarmDk = Ayar.alarmDk(p, vi, on);
                    if (BuildConfig.DEBUG) Log.i(TAG, "Alarm modu: " + alarm + " gösterim=" + gosterim + " dk=" + alarmDk
                            + " kilitli=" + AlarmEkrani.kilitli(c));
                    AlarmServisi.baslat(c, alarm, ilceAdi, gosterim, sesUri, alarmDk);
                }
            }
        } catch (RuntimeException e) {
            hata(c, "uyarı", e);
        }

        // 2) Widget'lar + kalıcı bildirim (aynı veri). Her adım ayrı korunur: biri patlarsa diğerleri yine çalışır.
        WidgetVerisi v = WidgetVerisi.hesapla(s, ilceId, simdi);
        int widget = 0;
        try {
            widget = Widgetlar.hepsiniGuncelle(c, v);
        } catch (RuntimeException e) {
            hata(c, "widget", e);
            widget = Widgetlar.sayi(c);
        }
        boolean kalici = Ayar.kalici(p);
        try {
            Bildirimler.kalici(c, kalici ? v : null);
        } catch (RuntimeException e) {
            hata(c, "kalıcı bildirim", e);
        }

        // 3) Tek sonraki alarm.
        a.gecisler = widget > 0 || kalici;
        // Sistem sayacı (Chronometer) 1 saatin altında biçim değiştirmek için 1 saat kala yeniden kurulmalı.
        a.saatKala = widget > 0 && Ayar.SAYAC_SISTEM.equals(Ayar.sayac(p));
        Optional<Planlayici.Plan> plan = Planlayici.sonraki(s.kaynak(), ilceId, simdi, a, s.bolge(ilceId));
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (!plan.isPresent()) {
            am.cancel(alarmNiyeti(c, 0));
            if (BuildConfig.DEBUG) Log.i(TAG, "Plan yok (" + neden + "): alarm iptal; widget=" + widget + " kalici=" + kalici
                    + " uyari=" + a.uyariVar() + " ilce=" + ilceId);
            return;
        }
        long an = plan.get().an.toEpochMilli();
        PendingIntent pi = alarmNiyeti(c, an);
        boolean kesin = kesinIzin(c);
        boolean alarmSaati = false;
        for (Planlayici.Olay o : plan.get().olaylar) {
            if (uyariMi(o) && Ayar.alarmModu(p, o.vakit.ordinal(), o.tur == Planlayici.Tur.ON_UYARI)) {
                alarmSaati = true;
                break;
            }
        }
        if (kesin) {
            try {
                if (alarmSaati) {
                    am.setAlarmClock(new AlarmManager.AlarmClockInfo(an, Bildirimler.uygulamayiAc(c, 2)), pi);
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, an, pi);
                }
            } catch (SecurityException e) {
                // İzin bu arada geri alındı: çökme yok, kesin olmayan yedek.
                kesin = false;
            }
        }
        if (!kesin) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, an, pi);
        if (BuildConfig.DEBUG) Log.i(TAG, "Plan (" + neden + "): " + yaz(plan.get().an) + " " + plan.get().olaylar
                + " kesin=" + kesin + (alarmSaati && kesin ? " setAlarmClock" : "") + " widget=" + widget
                + " kalici=" + kalici + " süre=" + (System.nanoTime() - t0) / 1_000_000 + " ms");
    }

    static final String SON_HATA = "son_hata";

    /** Hatayı log'a ve ayarlara yazar; Ayarlar → Hakkında'da görünür (ADB'siz teşhis). */
    static void hata(Context c, String yer, Throwable e) {
        if (BuildConfig.DEBUG) Log.e(TAG, "Hata (" + yer + ")", e);
        StringBuilder b = new StringBuilder();
        b.append(yaz(Instant.now()).replace('T', ' ')).append(" · ").append(yer).append(": ").append(e);
        int n = 0;
        for (StackTraceElement f : e.getStackTrace()) {
            if (f.getClassName().startsWith("org.ezancr") && n++ < 3) b.append("\n  at ").append(f);
        }
        Ayar.p(c).edit().putString(SON_HATA, b.toString()).apply();
    }

    private static String yaz(Instant t) {
        return t.atZone(ZoneId.systemDefault()).toLocalDateTime().toString();
    }
}
