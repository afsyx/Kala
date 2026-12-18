package org.ezancr.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.JavascriptInterface;

import org.ezancr.app.core.JsonYazici;
import org.ezancr.app.core.VakitServisi;

import java.util.Map;
import java.util.TreeMap;

/**
 * WebView'a "Android" adıyla açılan sade JS köprüsü. API belgesi ve tarayıcı mock'u: assets/bridge.js.
 *
 * Kurallar:
 *  - Yöntemler WebView'in köprü iş parçacığında çalışır; arayüz işi {@link MainActivity} üzerinden
 *    ana iş parçacığına aktarılır.
 *  - Yalnız basit tipler (String, boolean, double) alınır/döndürülür; yapılı veri JSON metnidir.
 *  - Uzun süren işler (konum, dosya içe aktarımı) hemen döner; sonuç olay olarak gelir
 *    (window.app._nativeEvent(tür, veri)).
 */
final class AppBridge {

    /** Ayar anahtarları yalnız bu karakterlerden oluşabilir; değer en fazla 200 karakter. */
    private static final String ANAHTAR = "[a-zA-Z0-9_]{1,40}";

    private final MainActivity activity;
    private final SharedPreferences ayarlar;

    AppBridge(MainActivity activity) {
        this.activity = activity;
        this.ayarlar = activity.getSharedPreferences("ayarlar", Context.MODE_PRIVATE);
    }

    private static VakitServisi servis() {
        return Uygulama.servis();
    }

    // ---------------------------------------------------------------- Kabuk

    @JavascriptInterface
    public String getAppVersion() {
        return BuildConfig.VERSION_NAME;
    }

    /** Güvenli alan boşlukları (CSS px): {"top":..,"right":..,"bottom":..,"left":..}. */
    @JavascriptInterface
    public String getInsets() {
        return activity.insetsJson();
    }

    /** Arka planda yakalanan son hata (yoksa ""); Hakkında'da gösterilir. */
    @JavascriptInterface
    public String sonHata() {
        return Ayar.p(activity).getString(Zamanlayici.SON_HATA, "");
    }

    @JavascriptInterface
    public boolean isSystemDark() {
        return activity.isSystemDark();
    }

    /**
     * Android "Animasyonları kaldır" (erişilebilirlik) ya da geliştirici seçeneklerinde animatör ölçeği 0: arayüz
     * animasyonları kapanır (WebView prefers-reduced-motion'ı her sürümde bu ayara bağlamaz).
     */
    @JavascriptInterface
    public boolean animasyonKapali() {
        return activity.animasyonKapali();
    }

    /** Tek iş aktarıcısı: R8 için tek sentetik Runnable sınıfı üretir (UI + ses callback + ses listesi). */
    private Runnable is(int op, String s, boolean f) {
        return () -> {
            switch (op) {
                case 0: activity.applySystemBarTheme(f); break;
                case 1: Sesler.dinlemeyiDurdur(); break;
                case 2: activity.sesDosyasiSec(); break;
                case 3: activity.bildirimIzniIste(); break;
                case 4: activity.ayarEkraniAc(s); break;
                case 5: activity.getWindow().getDecorView()
                        .performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); break;
                case 6: activity.konumBul(); break;
                case 7: activity.konumIzniIste(s); break;
                case 8: activity.takipGuncelle(f); break;
                case 9: Sesler.dinle(activity, s, f, is(11, s, false)); break;
                case 10: activity.kibleDurdur(); break;
                case 11: activity.emit("sesDinleme",
                        new JsonYazici().nesne().a("uri", s).nesneBitir().toString()); break;
                case 12: activity.emit("sesListesi", Sesler.listeJson(activity, f)); break;
            }
        };
    }

    private void ui(int op, String s, boolean f) {
        activity.runOnUiThread(is(op, s, f));
    }

    /** "light" (açık zemin → koyu simgeler) veya "dark". */
    @JavascriptInterface
    public void setSystemBarTheme(String theme) {
        ui(0, null, !"dark".equals(theme));
    }

    // ---------------------------------------------------------------- Ayarlar (kalıcı)

    /** Tüm ayarlar: {"anahtar":"değer",…}. */
    @JavascriptInterface
    public String ayarlar() {
        JsonYazici j = new JsonYazici().nesne();
        for (Map.Entry<String, ?> e : new TreeMap<>(ayarlar.getAll()).entrySet()) {
            if (e.getValue() instanceof String) j.a(e.getKey(), (String) e.getValue());
        }
        return j.nesneBitir().toString();
    }

    /** Ayar yazar (değer null/boş ise siler). Geçersiz anahtar → false. */
    @JavascriptInterface
    public boolean ayarYaz(String anahtar, String deger) {
        if (anahtar == null || !anahtar.matches(ANAHTAR)) return false;
        if (deger != null && deger.length() > 200) return false;
        SharedPreferences.Editor e = ayarlar.edit();
        if (deger == null || deger.isEmpty()) e.remove(anahtar);
        else e.putString(anahtar, deger);
        boolean ok = e.commit();
        // Uyarı / ilçe / widget görünümü değişti: eski alarm iptal edilip yenisi kurulur, widget'lar hemen yansır.
        if (ok && Ayar.yenilemeGerektirir(anahtar)) Zamanlayici.tazele(activity, "ayar:" + anahtar);
        return ok;
    }

    // ---------------------------------------------------------------- Uyarılar ve izinler

    /**
     * {"bildirim":"verildi"|"yok","kesin":bool,"pilKisitli":bool}. bildirim: Android 13+ izni ve uygulamanın
     * bildirim anahtarı; kesin: canScheduleExactAlarms(); pilKisitli: !isIgnoringBatteryOptimizations().
     */
    @JavascriptInterface
    public String uyariDurumu() {
        return new JsonYazici().nesne().a("bildirim", Bildirimler.izinVar(activity) ? "verildi" : "yok")
                .a("kesin", Zamanlayici.kesinIzin(activity)).a("pilKisitli", activity.pilKisitli())
                .a("tamEkran", AlarmServisi.tamEkranIzni(activity))
                .nesneBitir().toString();
    }

    // ---------------------------------------------------------------- Uyarı sesleri

    /**
     * Sistemdeki uygun sesler + kullanıcının ekledikleri → olay "sesListesi":
     * {"varsayilan":"<ad>","ozel":[{"uri","ad"}],"gruplar":[{"ad","sesler":[{"uri","ad"}]}]}.
     */
    @JavascriptInterface
    public void sesListesiIste(boolean alarm) {
        new Thread(is(12, null, alarm), "ses-listesi").start();
    }

    /** Seçili uyarı sesinin görünen adı ("Varsayılan" ya da sesin adı). */
    @JavascriptInterface
    public String sesAdi(String uri, boolean alarm) {
        String u = uri == null || uri.isEmpty() ? null : uri;
        return Sesler.seciliAd(activity, u, alarm);
    }

    /**
     * Ön dinleme (Ses: en çok 2 sn bildirim akışı; Alarm: en çok 5 sn alarm akışı; "" = varsayılan).
     * Bitince / durunca olay "sesDinleme" → {"uri"}.
     */
    @JavascriptInterface
    public void sesDinle(String uri, boolean alarm) {
        ui(9, uri == null ? "" : uri, alarm);
    }

    /** Ön dinlemeyi keser (ses sayfası kapanınca). */
    @JavascriptInterface
    public void sesDurdur() {
        ui(1, null, false);
    }

    /** SAF ses dosyası seçiciyi açar. Sonuç: olay "sesEkleme". */
    @JavascriptInterface
    public void sesDosyasiEkle() {
        ui(2, null, false);
    }

    /** Eklenen özel sesi siler. */
    @JavascriptInterface
    public boolean sesDosyasiSil(String uri) {
        return Sesler.ozelSil(activity, uri);
    }

    /** Bildirim izni ister (yalnız kullanıcı bir uyarıyı/kalıcı bildirimi açınca). Olay "bildirimIzni" → {durum}. */
    @JavascriptInterface
    public void bildirimIzniIste() {
        ui(3, null, false);
    }

    /**
     * Sistem ayar ekranını açar: "bildirim" | "kesin" (Alarmlar ve hatırlatıcılar) | "pil" | "uygulama" (uygulama
     * bilgisi / izinler) | "konum" (cihazın konum ayarı) | "tamEkran" (Android 14+ tam ekran bildirimleri).
     */
    @JavascriptInterface
    public void ayarEkraniAc(String tur) {
        ui(4, tur, false);
    }

    // ---------------------------------------------------------------- İl / ilçe

    @JavascriptInterface
    public String ilceAra(String sorgu) {
        return servis().araJson(sorgu == null ? "" : sorgu);
    }

    @JavascriptInterface
    public String ilce(String id) {
        return servis().ilceJson(id);
    }

    // ---------------------------------------------------------------- Vakitler

    @JavascriptInterface
    public String durum(String ilceId, double simdiMs) {
        return servis().durumJson(ilceId, (long) simdiMs);
    }

    @JavascriptInterface
    public String gunler(String ilceId, String baslangic, String bitis) {
        return servis().gunlerJson(ilceId, baslangic, bitis);
    }

    @JavascriptInterface
    public String ramazan(double simdiMs) {
        return servis().ramazanJson((long) simdiMs, Ayar.ilce(Ayar.p(activity)));
    }

    @JavascriptInterface
    public int saatFarkiMs(String ilceId, double anMs) {
        return servis().bolge(ilceId).getRules().getOffset(java.time.Instant.ofEpochMilli((long) anMs))
                .getTotalSeconds() * 1000;
    }

    // ---------------------------------------------------------------- Kıble pusulası

    /**
     * Pusulayı seçili ilçenin koordinatıyla başlatır. Dönüş: {"sensor":"donus"|"ivme-manyetik"|"yok","kible":…,
     * "sapma":…} (derece; kible Coğrafi Kuzey'e göre, sapma doğu pozitif). Sonra olay "kible" (en çok ~25 Hz).
     */
    @JavascriptInterface
    public String kibleBaslat(double enlem, double boylam) {
        if (Double.isNaN(enlem) || Double.isNaN(boylam) || Math.abs(enlem) > 90 || Math.abs(boylam) > 180) {
            return "{\"sensor\":\"yok\"}";
        }
        return activity.kibleBaslat(enlem, boylam);
    }

    /** Sensör dinleyicisini kapatır (Kıble sekmesinden çıkınca). */
    @JavascriptInterface
    public void kibleDurdur() {
        ui(10, null, false);
    }

    /** Kısa dokunsal tık (sekme göstergesi sürüklenirken her sekme sınırında). İzin gerektirmez. */
    @JavascriptInterface
    public void dokunsal() {
        ui(5, null, false);
    }

    // ---------------------------------------------------------------- Konum

    /**
     * Gerekirse izin ister, sonra tek seferlik konum alır. Sonuç: olay "konum" →
     * {"durum":"tamam","enlem":…,"boylam":…,"eski":bool,"enYakin":{"ilce":{…},"mesafeKm":…}} ya da
     * {"durum":"reddedildi"|"kapali"|"zaman-asimi"}.
     */
    @JavascriptInterface
    public void konumBul() {
        ui(6, null, false);
    }

    // ---------------------------------------------------------------- Konuma göre kullanım

    /**
     * {"acik","onPlan","arkaPlan","arkaPlanAyri" (Android 10+),"ayarSayfasi" (Android 11+: arka plan izni sistem
     * ekranında verilir),"servis","hassas","son","degisim"}.
     */
    @JavascriptInterface
    public String konumTakipDurumu() {
        return KonumTakibi.durumJson(activity);
    }

    /** "on" | "arka". Sonuç: olay "konumIzni" → {tur, durum}. */
    @JavascriptInterface
    public void konumIzniIste(String tur) {
        ui(7, "arka".equals(tur) ? "arka" : "on", false);
    }

    /** Güncel konumla ilçeyi şimdi günceller (zorla: histerezis yok). Sonuç: olay "konumTakip". */
    @JavascriptInterface
    public void konumTakipGuncelle(boolean zorla) {
        ui(8, null, zorla);
    }

    @JavascriptInterface
    public String dilVerisi() {
        return Dil.jsJson(activity);
    }

    @JavascriptInterface
    public String dilSec(String kod) {
        Ayar.p(activity).edit().putString("dil", kod == null ? "" : kod).apply();
        Bildirimler.kanallar(activity);
        Zamanlayici.tazele(activity, "dil");
        return Dil.jsJson(activity);
    }

    @JavascriptInterface
    public String renkVeri(String ayar, boolean koyu) {
        int[] p = org.ezancr.app.core.Renk.palet(ayar);
        int[] z = org.ezancr.app.core.Renk.zemin(p, koyu);
        JsonYazici j = new JsonYazici().nesne().ad("p").dizi();
        for (int x : p) j.d(org.ezancr.app.core.Renk.yaz(x));
        j.diziBitir().ad("z").dizi();
        for (int x : z) j.d(org.ezancr.app.core.Renk.yaz(x));
        j.diziBitir().a("y", org.ezancr.app.core.Renk.enYakinHazir(ayar));
        return j.nesneBitir().toString();
    }
}
