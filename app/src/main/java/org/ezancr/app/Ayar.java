package org.ezancr.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.ezancr.app.core.Planlayici;

/**
 * Arayüzün yazdığı kalıcı ayarların (SharedPreferences "ayarlar", bkz. AppBridge.ayarYaz) yerel taraftan okunması.
 * Anahtarlar JS ile ortaktır (assets/moduller/ayarlar.js):
 * <pre>
 *   ilce                 seçili ilçe kimliği
 *   uyari_0..5           "1" = vaktinde uyar (İmsak … Yatsı)
 *   once_0..5            "1".."240" = vakit öncesi uyar, dakika (yoksa / aralık dışıysa kapalı; eski 15/30/45 geçerli)
 *   gosterim_v_0..5      vaktinde gösterim: "bildirim" | "ustten" (varsayılan) | "tam"
 *   gosterim_o_0..5      ön uyarı gösterim: aynı değerler
 *   ses_v_0..5           vaktinde ses türü: "sessiz" | "titresim" | "ses" (varsayılan) | "alarm"
 *   ses_o_0..5           ön uyarı ses türü: aynı değerler
 *   ses_uri_v_0..5       Ses modu dosyası (bildirim sesleri / "ozel:<id>"; yoksa varsayılan bildirim sesi)
 *   ses_uri_o_0..5       ön uyarı Ses modu dosyası
 *   alarm_uri_v_0..5     Alarm modu dosyası (sistem/özel ses; yoksa varsayılan alarm sesi)
 *   alarm_uri_o_0..5     ön uyarı Alarm modu dosyası
 *   alarm_dk_v_0..5      Alarm modu otomatik susturma süresi ("1".."10" dk; varsayılan 10)
 *   alarm_dk_o_0..5      ön uyarı Alarm modu süresi
 *   kalici               "1" = kalıcı bildirim açık
 *   widget               "sistem" (varsayılan) | "acik" | "koyu" | "seffaf"
 *   renk                 ana renk anahtarı (ortak.js RENKLER)
 *   widget_sayac         widget geri sayımını yürüten: "sistem" | "uygulama" (varsayılan) | "kapali"
 *   konum_takip          "1" = konuma göre kullan (KonumTakibi; varsayılan kapalı)
 * </pre>
 * Varsayılan: hepsi kapalı. Bir uyarı açılınca Üstten düşen + Ses.
 * <p>Eski genel ayarların taşınması ({@link #gec}): eski global {@code ses}, {@code gosterim}, {@code alarm_ses},
 * {@code alarm_titresim} anahtarları 6 vaktin hem vaktinde ({@code v_}) hem ön uyarı ({@code o_}) yuvalarına
 * taşınır ve eski global anahtarlar silinir.
 */
final class Ayar {
    private Ayar() {}

    static final String DOSYA = "ayarlar";

    static SharedPreferences p(Context c) {
        return c.getSharedPreferences(DOSYA, Context.MODE_PRIVATE);
    }

    /** Değişince planlayıcı / widget / kalıcı bildirim yenilenmesi gereken anahtarlar. */
    static boolean yenilemeGerektirir(String anahtar) {
        return anahtar.equals("ilce") || anahtar.equals("kalici") || anahtar.equals("widget")
                || anahtar.equals("renk") || anahtar.equals(SAYAC) || anahtar.equals(KonumTakibi.ACIK)
                || anahtar.startsWith("uyari_") || anahtar.startsWith("once_")
                || anahtar.startsWith("ses_v_") || anahtar.startsWith("ses_o_")
                || anahtar.startsWith("gosterim_") || anahtar.startsWith("alarm_dk_");
    }

    /** Widget geri sayımını yürüten (anahtar ve değerler JS ile ortak: moduller/ayarlar.js). */
    static final String SAYAC = "widget_sayac";
    static final String SAYAC_UYGULAMA = "uygulama", SAYAC_SISTEM = "sistem", SAYAC_KAPALI = "kapali";

    /** "uygulama" | "sistem" | "kapali"; yazılmamış ya da bilinmeyen değer → "uygulama" (varsayılan, saniyesiz). */
    static String sayac(SharedPreferences p) {
        String s = p.getString(SAYAC, SAYAC_UYGULAMA);
        return SAYAC_SISTEM.equals(s) || SAYAC_KAPALI.equals(s) ? s : SAYAC_UYGULAMA;
    }

    static String ilce(SharedPreferences p) {
        return p.getString("ilce", null);
    }

    static boolean kalici(SharedPreferences p) {
        return "1".equals(p.getString("kalici", null));
    }

    static final String SES_SESSIZ = "sessiz", SES_TITRESIM = "titresim", SES_SES = "ses", SES_ALARM = "alarm";
    static final String GOS_BILDIRIM = "bildirim", GOS_USTTEN = "ustten", GOS_TAM = "tam";
    static final String GOSTERIM_ON = "gosterim_", SES_ON = "ses_", SES_URI_ON = "ses_uri_",
            ALARM_URI_ON = "alarm_uri_", ALARM_DK_ON = "alarm_dk_";
    static final int ALARM_DK_EN_AZ = 1, ALARM_DK_EN_COK = 10, ALARM_DK_VARSAYILAN = 10;

    static String yuva(int i, boolean on) {
        return (on ? "o_" : "v_") + Math.max(0, Math.min(5, i));
    }

    /** "sessiz" | "titresim" | "ses" | "alarm"; yazılmamış / bilinmeyen → "ses". */
    static String ses(SharedPreferences p, int i, boolean on) {
        String s = p.getString(SES_ON + yuva(i, on), SES_SES);
        return SES_SESSIZ.equals(s) || SES_TITRESIM.equals(s) || SES_ALARM.equals(s) ? s : SES_SES;
    }

    /** "bildirim" | "ustten" | "tam"; yazılmamış / bilinmeyen → "ustten". */
    static String gosterim(SharedPreferences p, int i, boolean on) {
        String g = p.getString(GOSTERIM_ON + yuva(i, on), GOS_USTTEN);
        return GOS_BILDIRIM.equals(g) || GOS_TAM.equals(g) ? g : GOS_USTTEN;
    }

    static boolean alarmModu(SharedPreferences p, int i, boolean on) {
        return SES_ALARM.equals(ses(p, i, on));
    }

    /** Seçilen ses URI'si (alarm/ses ayrı); seçilmediyse null (varsayılan). */
    static String sesDosya(SharedPreferences p, int i, boolean on, boolean alarm) {
        String s = p.getString((alarm ? ALARM_URI_ON : SES_URI_ON) + yuva(i, on), null);
        return s == null || s.isEmpty() ? null : s;
    }

    /** Alarm modu otomatik susturma süresi (1–10 dk); varsayılan 10. */
    static int alarmDk(SharedPreferences p, int i, boolean on) {
        String s = p.getString(ALARM_DK_ON + yuva(i, on), null);
        if (s == null) return ALARM_DK_VARSAYILAN;
        try {
            int d = Integer.parseInt(s.trim());
            if (d >= ALARM_DK_EN_AZ && d <= ALARM_DK_EN_COK) return d;
        } catch (NumberFormatException e) {
            // varsayılan
        }
        return ALARM_DK_VARSAYILAN;
    }

    /** Eski genel ayarları vakit ve uyarı türüne göre ayrı ayarlara taşır (idempotent; arayüzden önce). */
    static void gec(Context c) {
        SharedPreferences p = p(c);
        boolean eskiVar = p.contains("ses") || p.contains("gosterim")
                || p.contains("alarm_ses") || p.contains("alarm_titresim");
        if (!eskiVar) return;

        String s = p.getString("ses", null);
        if ("sesli".equals(s)) s = SES_SES;
        if (!SES_SESSIZ.equals(s) && !SES_TITRESIM.equals(s) && !SES_ALARM.equals(s)) s = SES_SES;

        String g = p.getString("gosterim", null);
        if (!GOS_BILDIRIM.equals(g) && !GOS_TAM.equals(g) && !GOS_USTTEN.equals(g)) {
            g = SES_ALARM.equals(s) ? GOS_TAM : GOS_USTTEN;
        }
        String uri = p.getString("alarm_ses", null);
        if (uri != null && uri.isEmpty()) uri = null;
        boolean sesUriTasi = uri != null && SES_SES.equals(s) && Sesler.bildirimSesiMi(c, uri);
        boolean alarmUriTasi = uri != null && SES_ALARM.equals(s);

        SharedPreferences.Editor e = p.edit();
        for (int i = 0; i < 6; i++) {
            for (int t = 0; t < 2; t++) {
                String y = yuva(i, t == 1);
                if (!p.contains(GOSTERIM_ON + y)) e.putString(GOSTERIM_ON + y, g);
                if (!p.contains(SES_ON + y)) e.putString(SES_ON + y, s);
                if (alarmUriTasi && !p.contains(ALARM_URI_ON + y)) e.putString(ALARM_URI_ON + y, uri);
                if (sesUriTasi && !p.contains(SES_URI_ON + y)) e.putString(SES_URI_ON + y, uri);
            }
        }
        e.remove("ses").remove("gosterim").remove("alarm_ses").remove("alarm_titresim");
        e.apply();
    }

    static Planlayici.Ayarlar uyarilar(SharedPreferences p) {
        Planlayici.Ayarlar a = new Planlayici.Ayarlar();
        for (int i = 0; i < 6; i++) {
            a.vaktinde[i] = "1".equals(p.getString("uyari_" + i, null));
            a.once[i] = Planlayici.Ayarlar.onceOku(p.getString("once_" + i, null));
        }
        return a;
    }
}
