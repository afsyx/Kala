package org.ezancr.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import org.ezancr.app.core.Renk;
import org.ezancr.app.core.Vakit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * İki widget'ın {@link RemoteViews} kurulumu.
 *
 * <ul>
 *   <li>Yalnız {@code @RemotableViewMethod} çağrıları: setTextViewText, setTextColor, setChronometer,
 *       setChronometerCountDown, setViewVisibility, setOnClickPendingIntent, setInt("setColorFilter" / "setImageAlpha").</li>
 *   <li>Geri sayımı yürüten (Ayar {@code widget_sayac}, kullanıcı seçer; her birinin ayrı düzen varyantı var):
 *       <b>sistem</b> (varsayılan): Chronometer (geri sayım; "7:49:12", 1 saatin altında "0:29:15"); uygulama
 *       uyanmaz, dakikalık alarm iptal edilir; 1 saat kala planlayıcı biçim için yeniden kurdurur.
 *       <b>uygulama</b>: düz metin ("7 sa 49 dk"); {@link DakikaAlici} dakikada bir, uyandırmasız alarmla yeniler
 *       (Chronometer'ı yanlış işleten başlatıcılar için, ör. HyperOS 4). <b>kapali</b>: geri sayım yok; kutusunu
 *       sıradaki vaktin saati alır.</li>
 *   <li>Boyut: Android 12+ {@code RemoteViews(Map<SizeF, RemoteViews>)}; anahtarlar başlatıcının bildirdiği gerçek
 *       boyutlar ({@code OPTION_APPWIDGET_SIZES}), yoksa düzenlerin en küçük boyutları. Eski sürümlerde seçenek
 *       paketindeki genişlik/yükseklikle aynı eşikler.</li>
 *   <li>Punto: autoSize yok. Her metnin puntosu kutusunun boyutundan {@link Paint#measureText} ile burada hesaplanır
 *       ({@link #puntolar}); aynı türden metinler (6 vakit adı, 6 saat) en uzun metne göre ortak puntoyu alır.
 *       Metinler tek satırdır; kutuya sığan punto seçildiği için kesilme ve "SS:DD" kırılması olmaz.</li>
 *   <li>Görünüm: Açık / Koyu / Şeffaf (şeffafta gölgeli "_s" düzenleri) + tek ana renk; ayar değişince hemen
 *       yeniden kurulur.</li>
 * </ul>
 */
final class Widgetlar {
    private Widgetlar() {}

    private static final int ILCE = 1, SAAT = 2, HUCRE = 4, SATIR = 8;

    /** Düzen türleri: {@link #puntolar} her birinin kutu geometrisini bilir (scripts/widget_duzenleri.py ile aynı). */
    private static final int T_KUCUK = 0, T_YATAY = 1, T_KALAN_GENIS = 2, T_KALAN_BUYUK = 3, T_TUM_SERIT = 4,
            T_TUM_KARE = 5, T_TUM_GENIS = 6, T_TUM_BUYUK = 7, T_TUM_KOMPAKT = 8;

    /** Geri sayımı yürüten (Ayar.sayac): düzen varyantı ve punto hesabı buna göre. */
    static final int M_UYGULAMA = 0, M_SISTEM = 1, M_KAPALI = 2;

    static int mod(String sayac) {
        return Ayar.SAYAC_SISTEM.equals(sayac) ? M_SISTEM : Ayar.SAYAC_KAPALI.equals(sayac) ? M_KAPALI : M_UYGULAMA;
    }

    /** Bir boyut aralığının düzeni. (en, boy) = bu düzenin kullanılacağı en küçük boyut (dp). */
    static final class Duzen {
        final int ozellik, tip;
        final float en, boy;

        Duzen(int tip, float en, float boy, int ozellik) {
            this.tip = tip;
            this.en = en;
            this.boy = boy;
            this.ozellik = ozellik;
        }
    }

    static final Duzen KUCUK = new Duzen(T_KUCUK, 40, 40, SAAT);
    static final Duzen YATAY = new Duzen(T_YATAY, 110, 40, SAAT);

    // Tüm Vakitler yalnız 6 vakitli düzenler içerir: küçültülse bile tek vakte düşmez.
    static final Duzen[] TUM = {
            // Kompakt 2×3 ve şerit 6×1 geri sayımsız: üç modda aynı düzen.
            new Duzen(T_TUM_KOMPAKT, 110, 40, HUCRE),
            new Duzen(T_TUM_SERIT, 220, 40, HUCRE),
            new Duzen(T_TUM_KARE, 110, 125, SAAT | HUCRE),
            new Duzen(T_TUM_GENIS, 220, 115, ILCE | SAAT | HUCRE),
            new Duzen(T_TUM_BUYUK, 220, 240, ILCE | SAAT | HUCRE | SATIR),
    };
    static final Duzen[] KALAN = {
            KUCUK, YATAY,
            new Duzen(T_KALAN_GENIS, 220, 40, ILCE | SAAT),
            new Duzen(T_KALAN_BUYUK, 110, 125, ILCE | SAAT),
    };

    /** Başlatıcı henüz boyut bildirmediyse (0×0) kullanılacak varsayılan düzen: Tüm → 4×2, Kalan → 2×1. */
    private static Duzen varsayilan(Duzen[] duzenler) {
        return duzenler == TUM ? TUM[3] : YATAY;
    }

    // Hücreler ve satırlar RemoteViews.addView ile eklenir (tek R.layout.widget_hucre / widget_satir şablonu).

    /**
     * Widget renkleri (0xAARRGGBB). Palet uygulamayla aynı: {@link Renk#palet} (hazır ya da kullanıcının eklediği
     * renk). Zemin ve vurgu katmanları beyaz şekillerdir; burada {@code setColorFilter} + {@code setImageAlpha} ile
     * boyanır (hazır çizim yok; API 26+). Saydamlıklar style.css ile aynı oranlar: panel %96, panel çizgisi açık
     * #22282A %10 / koyu beyaz %8, vurgu tonu açık %15 / koyu %17, vurgu çizgisi açık %42 / koyu %45; şeffaf
     * görünümde %18 siyah perde ve %85 dolu vurgu. Vurgu tonu ve şeffaftaki dolgu rengin kendisidir (özel renk
     * birebir); vurgu renginde yazı ve çizgi paletin "vurgu metni"dir (renk zemine karşı < 3:1 ise ana metin),
     * şeffaftaki dolu vurgunun üstündeki yazı paletin "vurgu üstü yazı"sı (beyaz ya da koyu).
     */
    static final class Tema {
        final boolean seffaf;
        final int zemin, zeminCizgi; // 0 = yok
        final int ana, ikincil, kalan, vurguDolgu, vurguCizgi, vurguMetin;
        /** Sistem temasını izlerken gece (dark) karşılıkları (null ise sabit tema). */
        final Tema gece;
        /** Geri sayımı yürüten: {@link #M_UYGULAMA} | {@link #M_SISTEM} | {@link #M_KAPALI}. */
        int sayac = M_UYGULAMA;

        Tema(boolean seffaf, int zemin, int zeminCizgi, int ana, int ikincil, int kalan, int vurguDolgu,
             int vurguCizgi, int vurguMetin, Tema gece) {
            this.seffaf = seffaf;
            this.zemin = zemin;
            this.zeminCizgi = zeminCizgi;
            this.ana = ana;
            this.ikincil = ikincil;
            this.kalan = kalan;
            this.vurguDolgu = vurguDolgu;
            this.vurguCizgi = vurguCizgi;
            this.vurguMetin = vurguMetin;
            this.gece = gece;
        }
    }

    private static int argb(int alfa, int rgb) {
        return alfa << 24 | (rgb & 0xFFFFFF);
    }

    static boolean sistemKoyu(Context c) {
        int gece = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return gece == Configuration.UI_MODE_NIGHT_YES;
    }

    static Tema tema(Context c, SharedPreferences p) {
        Tema t = gorunum(p, sistemKoyu(c));
        t.sayac = mod(Ayar.sayac(p));
        return t;
    }

    private static Tema sabitGorunum(int[] r, String tur, Tema gece) {
        if ("seffaf".equals(tur)) {
            return new Tema(true, 0, 0, 0xFFFFFFFF, 0xFFF0F2F1, 0xFFFFFFFF, argb(0xD9, r[0]), 0,
                    argb(0xFF, r[8]), null);
        }
        boolean koyu = "koyu".equals(tur);
        int vurgu = koyu ? r[7] : r[6];
        int metin = argb(0xFF, vurgu);
        return new Tema(false, argb(0xF5, Renk.widgetZemin(r, koyu)), argb(koyu ? 0x38 : 0x30, vurgu),
                argb(0xFF, koyu ? Renk.KOYU_METIN : Renk.ACIK_METIN),
                argb(0xFF, koyu ? Renk.KOYU_SOLUK : Renk.ACIK_SOLUK), metin,
                argb(koyu ? 0x2B : 0x26, koyu ? r[1] : r[0]), argb(koyu ? 0x73 : 0x6B, vurgu), metin, gece);
    }

    private static Tema gorunum(SharedPreferences p, boolean sistemKoyu) {
        String gorunum = p.getString("widget", "sistem");
        int[] r = Renk.palet(p.getString("renk", "yesil"));
        if ("sistem".equals(gorunum)) {
            if (DUZ_ZEMIN) return sabitGorunum(r, "acik", sabitGorunum(r, "koyu", null));
            return sabitGorunum(r, sistemKoyu ? "koyu" : "acik", null);
        }
        return sabitGorunum(r, gorunum, null);
    }

    private static void gorunur(RemoteViews r, int id, boolean v) {
        r.setViewVisibility(id, v ? View.VISIBLE : View.GONE);
    }

    /** Beyaz şekil katmanını {@code renk} (0xAARRGGBB) ile boyar; renk 0 ise gizler. */
    private static void boya(RemoteViews r, int id, int renk) {
        gorunur(r, id, renk != 0);
        if (renk == 0) return;
        r.setInt(id, "setColorFilter", renk | 0xFF000000);
        r.setInt(id, "setImageAlpha", renk >>> 24);
    }

    /**
     * Zemin/vurgu boyama yolu. Android 12+ (API 31): düz FrameLayout katmanlarına {@code setBackgroundColor}.
     * API 26-30: beyaz şekil ImageView + setColorFilter/setImageAlpha köşeleri korur.
     */
    static final boolean DUZ_ZEMIN = Build.VERSION.SDK_INT >= 31;

    private static void metinRengi(RemoteViews r, int id, Tema t, int acikRenk, int koyuRenk) {
        if (t.gece != null && Build.VERSION.SDK_INT >= 31) {
            r.setColorInt(id, "setTextColor", acikRenk, koyuRenk);
        } else {
            r.setTextColor(id, acikRenk);
        }
    }

    private static void duzBoyaTema(RemoteViews r, int dis, int ic, Tema t, boolean vurgu) {
        int aDolgu = vurgu ? t.vurguDolgu : t.zemin;
        int aCizgi = vurgu ? t.vurguCizgi : t.zeminCizgi;
        int aTaban = vurgu ? (t.seffaf ? 0 : t.zemin) : 0;
        if (t.gece != null && Build.VERSION.SDK_INT >= 31) {
            Tema g = t.gece;
            int kDolgu = vurgu ? g.vurguDolgu : g.zemin;
            boolean var = aDolgu != 0 || kDolgu != 0;
            gorunur(r, dis, var);
            if (!var) return;
            int aIc = aTaban == 0 ? aDolgu : ustune(aDolgu, aTaban);
            int kIc = vurgu ? ustune(kDolgu, g.zemin) : kDolgu;
            r.setColorInt(dis, "setBackgroundColor", ustune(aCizgi, aIc),
                    ustune(vurgu ? g.vurguCizgi : g.zeminCizgi, kIc));
            r.setColorInt(ic, "setBackgroundColor", aIc, kIc);
            return;
        }
        gorunur(r, dis, aDolgu != 0);
        if (aDolgu == 0) return;
        int icRenk = aCizgi == 0 ? 0 : (aTaban == 0 ? aDolgu : ustune(aDolgu, aTaban));
        r.setInt(dis, "setBackgroundColor", aCizgi == 0 ? aDolgu : ustune(aCizgi, icRenk));
        r.setInt(ic, "setBackgroundColor", icRenk);
    }

    /** Yarı saydam {@code ust} rengini {@code alt}'ın üstüne karıştırır; saydamlık {@code alt}'ınki (ya da üstün). */
    static int ustune(int ust, int alt) {
        double a = (ust >>> 24) / 255.0;
        int sonuc = 0;
        for (int k = 0; k <= 16; k += 8) {
            int u = ust >> k & 255, b = alt >> k & 255;
            sonuc |= (int) Math.round(u * a + b * (1 - a)) << k;
        }
        return Math.max(alt >>> 24, ust >>> 24) << 24 | sonuc;
    }

    // ------------------------------------------------------------------ Kurulum

    /**
     * Az satırlı başlatıcılarda (1 satır 105–135 dp) tek satırlık yatay veya 1×1 kartların dikeyde şişip kare/direk
     * gibi görünmesini önleyen kart yüksekliği tavanı (dp). Çok satırlı düzenlerde (≥2 satır) sınır uygulanmaz.
     */
    private static float tavanBoy(Duzen d, float en, float boy) {
        switch (d.tip) {
            case T_KUCUK:
                // 1×1: her telefonda uygulama ikonlarıyla uyumlu kare oran.
                return Math.max(48f, Math.min(80f, en * 1.02f));
            case T_YATAY:
                // 2×1: ikon yüksekliğiyle hizalı (HyperOS'ta sistem widget'larıyla aynı boy, ~0,40 oran).
                return Math.max(56f, Math.min(76f, en * 0.40f));
            case T_TUM_KOMPAKT:
                return Math.max(76f, Math.min(104f, en * 0.72f));
            case T_TUM_SERIT:
                return 84f;
            case T_KALAN_GENIS:
                // 4×1 (alçak şerit) iken şişmesin; 4×2 (≥115 dp) iken tüm alanı kullansın.
                return boy < 115f ? 84f : boy;
            default:
                return boy;
        }
    }

    /** {@code en × boy} dp: metin puntolarının hesaplandığı widget boyutu. */
    static RemoteViews kur(Context c, Duzen d, Tema t, WidgetVerisi v, PendingIntent ac, float en, float boy) {
        int m = t.sayac;
        RemoteViews r = new RemoteViews(c.getPackageName(), t.seffaf ? R.layout.widget_kok_s : R.layout.widget_kok);
        r.setOnClickPendingIntent(R.id.w_kart, ac);
        float tavan = tavanBoy(d, en, boy);
        float padDp = boy > tavan + 2f ? (boy - tavan) / 2f : 0f;
        int padPx = padDp > 0f ? Math.round(padDp * c.getResources().getDisplayMetrics().density) : 0;
        r.setViewPadding(R.id.w_kok, 0, padPx, 0, padPx);
        float kartBoy = Math.max(d.boy, boy - padDp * 2f);
        if (DUZ_ZEMIN) {
            r.setViewVisibility(R.id.w_zemin, View.GONE);
            r.setViewVisibility(R.id.w_zcizgi, View.GONE);
            duzBoyaTema(r, R.id.w_zdis, R.id.w_zic, t, false);
        } else {
            boya(r, R.id.w_zemin, t.zemin);
            boya(r, R.id.w_zcizgi, t.zeminCizgi);
        }

        Tema g = t.gece != null ? t.gece : t;
        boolean ustVar = d.tip != T_TUM_SERIT && d.tip != T_TUM_KOMPAKT;
        gorunur(r, R.id.w_ust, ustVar);
        long kalanMs = v.hedefMs - System.currentTimeMillis();
        long kalanDk = Math.max(0, kalanMs) / 60_000;

        if (ustVar) {
            r.setTextViewText(R.id.w_ad, v.ok ? Dil.vakitAdi(c, v.siradaki) : v.mesaj);
            boolean kucukOk = d.tip == T_KUCUK && v.ok;
            metinRengi(r, R.id.w_ad, t, kucukOk ? t.ikincil : t.ana, kucukOk ? g.ikincil : g.ana);
            gorunur(r, R.id.w_kalan, m == M_UYGULAMA && v.ok);
            gorunur(r, R.id.w_kalan_sn, m == M_SISTEM && v.ok);
            if (m == M_UYGULAMA) {
                if (d.tip == T_KUCUK) {
                    if (v.ok) {
                        long sa = kalanDk / 60, dk = kalanDk % 60;
                        r.setTextViewText(R.id.w_kalan, sa > 0 ? sa + (dk < 10 ? ":0" : ":") + dk : dk + " " + Dil.t(c, 27));
                    }
                } else {
                    r.setTextViewText(R.id.w_kalan, v.ok ? kalanMetni(c, kalanMs) : "");
                }
                metinRengi(r, R.id.w_kalan, t, t.kalan, g.kalan);
            } else if (m == M_SISTEM) {
                r.setChronometer(R.id.w_kalan_sn, SystemClock.elapsedRealtime() + (v.ok ? kalanMs : 0),
                        v.ok && kalanMs < 3_600_000L ? "0:%s" : null, v.ok);
                if (v.ok) r.setChronometerCountDown(R.id.w_kalan_sn, true);
                metinRengi(r, R.id.w_kalan_sn, t, t.kalan, g.kalan);
            }
            boolean buyukSaat = m == M_KAPALI;
            if ((d.ozellik & SAAT) != 0 || buyukSaat) {
                r.setTextViewText(R.id.w_saat, v.ok ? v.siradakiSaat : "");
                if (d.tip == T_KUCUK) gorunur(r, R.id.w_saat, v.ok);
                metinRengi(r, R.id.w_saat, t, buyukSaat ? t.kalan : t.ikincil, buyukSaat ? g.kalan : g.ikincil);
            }
            boolean ilceVar = (d.ozellik & ILCE) != 0;
            gorunur(r, R.id.w_ilce, ilceVar);
            if (ilceVar) {
                r.setTextViewText(R.id.w_ilce, v.ok ? v.ilceAdi + (v.yaklasik ? " ~" : "") : "");
                metinRengi(r, R.id.w_ilce, t, t.ikincil, g.ikincil);
            }
        }
        float[] hp = puntolar(c, r, d, m, v, en, kartBoy, c.getResources().getConfiguration().fontScale);
        boolean hucreVar = (d.ozellik & HUCRE) != 0;
        boolean buyukListe = d.tip == T_TUM_BUYUK;
        boolean ikiSatir = d.tip == T_TUM_KARE || d.tip == T_TUM_KOMPAKT;
        gorunur(r, R.id.w_r0, hucreVar && !buyukListe);
        gorunur(r, R.id.w_r1, ikiSatir);
        gorunur(r, R.id.w_rv, buyukListe);
        if (hucreVar) {
            if (buyukListe) {
                r.removeAllViews(R.id.w_rv);
            } else {
                r.removeAllViews(R.id.w_r0);
                if (ikiSatir) r.removeAllViews(R.id.w_r1);
            }
            int sablon = buyukListe
                    ? (t.seffaf ? R.layout.widget_satir_s : R.layout.widget_satir)
                    : (t.seffaf ? R.layout.widget_hucre_s : R.layout.widget_hucre);
            for (int i = 0; i < 6; i++) {
                RemoteViews h = new RemoteViews(c.getPackageName(), sablon);
                boolean vurgu = v.ok && i == v.siradaki;
                h.setTextViewText(R.id.w_n, Dil.vakitAdi(c, i));
                h.setTextViewText(R.id.w_t, v.saatler[i]);
                if (hp != null) {
                    punto(h, R.id.w_n, hp[0]);
                    punto(h, R.id.w_t, hp[1]);
                }
                metinRengi(h, R.id.w_n, t, vurgu ? t.vurguMetin : t.ikincil, vurgu ? g.vurguMetin : g.ikincil);
                metinRengi(h, R.id.w_t, t, vurgu ? t.vurguMetin : t.ana, vurgu ? g.vurguMetin : g.ana);
                if (DUZ_ZEMIN) {
                    if (vurgu) duzBoyaTema(h, R.id.w_hd, R.id.w_hi, t, true);
                    else h.setViewVisibility(R.id.w_hd, View.GONE);
                } else {
                    boya(h, R.id.w_hz, vurgu ? t.vurguDolgu : 0);
                    boya(h, R.id.w_hc, vurgu ? t.vurguCizgi : 0);
                }
                r.addView(buyukListe ? R.id.w_rv : (ikiSatir && i >= 3 ? R.id.w_r1 : R.id.w_r0), h);
            }
        }
        return r;
    }

    // ------------------------------------------------------------------ Punto

    /** Metin genişliğinde güvenlik payı (başlatıcı yuvarlaması, yazı tipi farkı); yükseklikte satır payı. */
    private static final float EN_PAYI = 0.92f, BOY_PAYI = 0.96f;
    /** TextView yatay dolgusu (W stili: 2 dp + 2 dp) ve hücre dolgusu (1 dp + 1 dp). */
    private static final float METIN_DOLGU = 4, HUCRE_DOLGU = 2;

    /** Üst bölüm punto profilleri (×100): {sOran, gapK, sMax, aMaxK, kKat, khOran, ahOran, gapA, kMax, aMaxA, aKat}. */
    private static final short[] PROF = {
        52, 800, 3000, 2000, 82, 62, 30, 400, 3400, 1300, 60, // 0: T_YATAY
        50, 1000, 4600, 3000, 78, 62, 28, 600, 4400, 1350, 56, // 1: T_KALAN_GENIS (alçak)
        50, 1000, 4600, 3000, 78, 54, 22, 600, 5600, 1800, 44, // 2: T_KALAN_GENIS (yüksek)
        52, 600, 2600, 1800, 82, 60, 30, 400, 2800, 1150, 58, // 3: T_TUM_KARE
        50, 800, 3000, 2200, 82, 50, 24, 600, 3800, 1350, 48, // 4: T_TUM_GENIS
        50, 1000, 3400, 2600, 82, 50, 24, 600, 4400, 1600, 48, // 5: T_TUM_BUYUK
    };

    private static Paint yaziBoyasi(String aile) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.create(aile, Typeface.NORMAL));
        p.setFontFeatureSettings("tnum");
        p.setTextSize(100);
        return p;
    }

    /** Metin genişliği {@code genis} için {@code en × boy} dp kutuya sığan en büyük punto (dp). */
    private static float siganGenis(Paint p, float genis, float en, float boy, float ust) {
        Paint.FontMetrics fm = p.getFontMetrics();
        float s = Math.min(ust, Math.min(100f * Math.max(en, 1) * EN_PAYI / Math.max(1f, genis),
                100f * Math.max(boy, 1) * BOY_PAYI / (fm.descent - fm.ascent)));
        return Math.max(5f, (float) Math.floor(s * 2) / 2f); // 0,5 dp adım
    }

    private static float sigan(Paint p, String m, float en, float boy, float ust) {
        return siganGenis(p, m == null ? 1 : p.measureText(m), en, boy, ust);
    }

    private static float sigan(Paint p, String[] metinler, float en, float boy, float ust) {
        float genis = 1;
        for (String m : metinler) if (m != null) genis = Math.max(genis, p.measureText(m));
        return siganGenis(p, genis, en, boy, ust);
    }

    private static void ustOlc(RemoteViews r, Paint orta, boolean yok, int kalanId, String ad, String kalanM,
                               String adSaatM, float olcek, int p, float w, float bhK, float bhA) {
        int k = p * 11;
        if (yok) {
            float sOran = PROF[k] / 100f;
            float sp = sigan(orta, kalanM, w * sOran - METIN_DOLGU, bhK, PROF[k + 2] / 100f * olcek);
            punto(r, R.id.w_ad, sigan(orta, ad, w * (0.96f - sOran) - METIN_DOLGU - PROF[k + 1] / 100f, bhK,
                    Math.min(PROF[k + 3] / 100f * olcek, sp * (PROF[k + 4] / 100f))));
            punto(r, R.id.w_saat, sp);
        } else {
            float kp = sigan(orta, kalanM, w, bhA * (PROF[k + 5] / 100f), PROF[k + 8] / 100f * olcek);
            float ap = sigan(orta, adSaatM, w - PROF[k + 7] / 100f - METIN_DOLGU * 2, bhA * (PROF[k + 6] / 100f),
                    Math.min(PROF[k + 9] / 100f * olcek, kp * (PROF[k + 10] / 100f)));
            punto(r, kalanId, kp);
            punto(r, R.id.w_ad, ap);
            punto(r, R.id.w_saat, ap);
        }
    }

    private static void punto(RemoteViews r, int id, float dp) {
        r.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp);
    }

    /** Kalan süre metni: yerelleştirilmiş saat/dakika birimleriyle ("7 sa 49 dk", "49 dk"). */
    static String kalanMetni(Context c, long ms) {
        long dk = Math.max(0, ms) / 60_000;
        String dkB = Dil.t(c, 27);
        return dk >= 60 ? (dk / 60) + " " + Dil.t(c, 26) + " " + (dk % 60) + " " + dkB : dk + " " + dkB;
    }

    private static String kalanOrnek(Context c, WidgetVerisi v, int m) {
        long dk = Math.max(0, v.hedefMs - System.currentTimeMillis()) / 60_000;
        String ss = dk >= 600 ? "88" : "8";
        return m == M_SISTEM ? ss + ":88:88" : ss + " " + Dil.t(c, 26) + " 88 " + Dil.t(c, 27);
    }

    /**
     * Düzen geometrisi (scripts/widget_duzenleri.py ile aynı ağırlık/dolgu) üzerinden her metnin kutusunu bulur ve
     * puntosunu verir. {@code W × H}: widget boyutu (dp).
     */
    static float[] puntolar(Context c, RemoteViews r, Duzen d, int m, WidgetVerisi v, float W, float H, float olcek) {
        Paint normal = yaziBoyasi("sans-serif"), orta = yaziBoyasi("sans-serif-medium");
        String ad = v.ok ? Dil.vakitAdi(c, v.siradaki) : v.mesaj;
        String saat = v.ok ? v.siradakiSaat : "";
        boolean yok = m == M_KAPALI;
        String kalanM = yok ? saat : kalanOrnek(c, v, m);
        String ilceM = v.ok ? v.ilceAdi + (v.yaklasik ? " ~" : "") : "";
        String[] adlar = new String[6];
        for (int i = 0; i < 6; i++) adlar[i] = Dil.vakitAdi(c, i);
        int kalanId = m == M_SISTEM ? R.id.w_kalan_sn : R.id.w_kalan;
        String adSaatM = ad + " " + saat;
        float w, h;
        switch (d.tip) {
            case T_KUCUK: {
                w = W - 8; h = H - 8;
                if (yok) {
                    float sp = sigan(orta, kalanM, w, h * 0.56f, 28 * olcek);
                    punto(r, R.id.w_ad, sigan(orta, ad, w - METIN_DOLGU, h * 0.30f, Math.min(15 * olcek, sp * 0.8f)));
                    punto(r, R.id.w_saat, sp);
                    break;
                }
                String olcu = kalanM;
                float kh = 0.42f, kMax = 24, ah = 0.24f, aKat = 0.90f;
                if (m == M_UYGULAMA) {
                    long dk = Math.max(0, v.hedefMs - System.currentTimeMillis()) / 60_000;
                    if (v.ok && dk >= 60) {
                        olcu = dk >= 600 ? "88:88" : "8:88";
                        kh = 0.48f; kMax = 28; ah = 0.23f; aKat = 0.66f;
                    } else {
                        olcu = "88 dk";
                        kh = 0.44f; kMax = 26; aKat = 0.72f;
                    }
                }
                float kp = sigan(orta, olcu, w, h * kh, kMax * olcek);
                float lim = Math.min(13 * olcek, kp * aKat);
                punto(r, R.id.w_ad, sigan(orta, ad, w - METIN_DOLGU, h * ah, lim));
                punto(r, kalanId, kp);
                punto(r, R.id.w_saat, sigan(normal, saat, w - METIN_DOLGU, h * ah, lim));
                break;
            }
            case T_YATAY:
                ustOlc(r, orta, yok, kalanId, ad, kalanM, adSaatM, olcek, 0, yok ? W - 12 : W - 8, H - 12, H - 8);
                break;
            case T_KALAN_GENIS: {
                w = W - 12; h = H - 12;
                boolean ilceVar = H >= 95;
                gorunur(r, R.id.w_ilce, ilceVar);
                if (ilceVar) punto(r, R.id.w_ilce, sigan(normal, ilceM, w - METIN_DOLGU, h * (yok ? 0.16f : 0.14f), 13 * olcek));
                ustOlc(r, orta, yok, kalanId, ad, kalanM, adSaatM, olcek, ilceVar ? 2 : 1, w, ilceVar ? h * 0.66f : h, h);
                break;
            }
            case T_KALAN_BUYUK: {
                w = W - 16; h = H - 16;
                punto(r, R.id.w_ilce, sigan(normal, ilceM, w - METIN_DOLGU, h * 0.12f, 14 * olcek));
                if (yok) {
                    float sp = sigan(orta, kalanM, w, h * 0.36f, 54 * olcek);
                    punto(r, R.id.w_ad, sigan(orta, ad, w - METIN_DOLGU, h * 0.22f, Math.min(28 * olcek, sp * 0.72f)));
                    punto(r, R.id.w_saat, sp);
                } else {
                    float kp = sigan(orta, kalanM, w, h * 0.36f, 64 * olcek);
                    float ap = sigan(orta, adSaatM, w - 6 - METIN_DOLGU * 2, h * 0.16f, Math.min(20 * olcek, kp * 0.50f));
                    punto(r, kalanId, kp);
                    punto(r, R.id.w_ad, ap);
                    punto(r, R.id.w_saat, ap);
                }
                break;
            }
            case T_TUM_KOMPAKT:
                return hucreler(normal, orta, adlar, v.saatler, (W - 8) / 3 - HUCRE_DOLGU, (H - 8) / 2 - HUCRE_DOLGU, olcek);
            case T_TUM_SERIT:
                return hucreler(normal, orta, adlar, v.saatler, (W - 8) / 6 - HUCRE_DOLGU, (H - 8) - HUCRE_DOLGU, olcek);
            case T_TUM_KARE: {
                w = W - 12; h = H - 12;
                float ust = h * 1.15f / 3.25f;
                ustOlc(r, orta, yok, kalanId, ad, kalanM, adSaatM, olcek, 3, w, ust, ust);
                return hucreler(normal, orta, adlar, v.saatler, w / 3 - HUCRE_DOLGU, h * 1.05f / 3.25f - HUCRE_DOLGU, olcek);
            }
            case T_TUM_GENIS: {
                w = W - 16; h = H - 16;
                float ust = h * 1.25f / 2.25f;
                punto(r, R.id.w_ilce, sigan(normal, ilceM, w - METIN_DOLGU, ust * 0.22f, 12 * olcek));
                ustOlc(r, orta, yok, kalanId, ad, kalanM, adSaatM, olcek, 4, w, ust * 0.62f, ust);
                return hucreler(normal, orta, adlar, v.saatler, w / 6 - HUCRE_DOLGU, h / 2.25f - HUCRE_DOLGU, olcek);
            }
            case T_TUM_BUYUK: {
                w = W - 20; h = H - 20;
                float ustPay = yok ? 2.4f : 3.0f;
                float u = h / (ustPay + 6f), ust = u * ustPay;
                punto(r, R.id.w_ilce, sigan(normal, ilceM, w - METIN_DOLGU, ust * (yok ? 0.24f : 0.18f), 13 * olcek));
                ustOlc(r, orta, yok, kalanId, ad, kalanM, adSaatM, olcek, 5, w, ust * 0.62f, ust);
                float sw = (w - 8) / 2 - METIN_DOLGU, sh = u - 8;
                return new float[] {sigan(normal, adlar, sw, sh, 18 * olcek),
                        sigan(orta, v.saatler, sw, sh, 18 * olcek)};
            }
            default:
                return null;
        }
        return null;
    }

    /** 6 hücre (ad üstte 1 pay, saat altta 1,3 pay): bütün adlar tek ortak punto, bütün saatler tek ortak punto. */
    private static float[] hucreler(Paint normal, Paint orta, String[] adlar, String[] saatler, float hucreEn,
                                    float hucreBoy, float olcek) {
        float en = hucreEn - METIN_DOLGU;
        float pa = sigan(normal, adlar, en, hucreBoy / 2.3f, 13 * olcek);
        float ps = sigan(orta, saatler, en, hucreBoy * 1.3f / 2.3f, 17 * olcek);
        return new float[] {pa, ps};
    }

    /**
     * Boyut haritası (API 31+) ya da seçenek paketine göre tek düzen. API 31+: anahtarlar başlatıcının bildirdiği
     * gerçek boyutlardır (dikey/yatay); her biri için düzen {@link #sec} ile seçilir ve puntolar o boyuta göre
     * hesaplanır. Bildirilmemişse düzenlerin en küçük boyutları anahtar olur (puntolar da onlara göre: küçük ama
     * kesilmez). Boyut değişince {@code onAppWidgetOptionsChanged} → yeniden kurulur.
     */
    static RemoteViews kur(Context c, Duzen[] duzenler, Tema t, WidgetVerisi v, PendingIntent ac, Bundle secenek) {
        int minEn = secenek == null ? 0 : secenek.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int maxEn = secenek == null ? 0 : secenek.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0);
        int minBoy = secenek == null ? 0 : secenek.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        int maxBoy = secenek == null ? 0 : secenek.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        // Seçenek paketindeki MIN/MAX boyutlar başlatıcının widget'a ayırdığı hücre alanıdır; AppWidgetHostView buna
        // varsayılan dolgu (ör. 8 dp × 2) ekleyebilir. Bu boyutlarla punto hesaplanırken dolgu düşülür (kesilmesin:
        // API 28 emülatöründe düşülmeyince "Akşa", "06:2" kesiliyordu). OPTION_APPWIDGET_SIZES ise zaten dolgusuzdur.
        int[] dolgu = dolguDp(c);
        if (Build.VERSION.SDK_INT >= 31) {
            List<SizeF> boyutlar = boyutlar(secenek);
            if (boyutlar.isEmpty() && minEn > 0 && maxBoy > 0) {
                minEn = Math.max(1, minEn - dolgu[0]);
                maxEn = Math.max(0, maxEn - dolgu[0]);
                minBoy = Math.max(0, minBoy - dolgu[1]);
                maxBoy = Math.max(1, maxBoy - dolgu[1]);
                boyutlar.add(new SizeF(minEn, maxBoy));         // dikey
                boyutlar.add(new SizeF(maxEn > 0 ? maxEn : minEn, minBoy > 0 ? minBoy : maxBoy)); // yatay
            }
            Map<SizeF, RemoteViews> m = new LinkedHashMap<>();
            if (boyutlar.isEmpty()) {
                for (Duzen d : duzenler) m.put(new SizeF(d.en, d.boy), kur(c, d, t, v, ac, d.en, d.boy));
            } else {
                for (SizeF s : boyutlar) {
                    if (m.size() >= 16 || m.containsKey(s)) continue; // RemoteViews haritası en çok 16 boyut
                    m.put(s, kur(c, sec(duzenler, s.getWidth(), s.getHeight()), t, v, ac, s.getWidth(),
                            s.getHeight()));
                }
            }
            return new RemoteViews(m);
        }
        // Eski sürümler (API 26–30): geçerli ekran yöneliminin gerçek boyutu (dikeyde MIN_WIDTH × MAX_HEIGHT,
        // yatayda MAX_WIDTH × MIN_HEIGHT). Dikeyde MIN_HEIGHT kullanmak yatay yüksekliği esas alıp yazıları küçültüyordu.
        boolean yatay = c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int hamEn = yatay ? (maxEn > 0 ? maxEn : minEn) : (minEn > 0 ? minEn : maxEn);
        int hamBoy = yatay ? (minBoy > 0 ? minBoy : maxBoy) : (maxBoy > 0 ? maxBoy : minBoy);
        if (hamEn <= 0 && hamBoy <= 0) {
            Duzen d = varsayilan(duzenler);
            return kur(c, d, t, v, ac, d.en, d.boy);
        }
        float icEn = hamEn > 0 ? Math.max(1, hamEn - dolgu[0]) : 0;
        float icBoy = hamBoy > 0 ? Math.max(1, hamBoy - dolgu[1]) : 0;
        Duzen d = sec(duzenler, icEn, icBoy);
        float en = icEn > 0 ? Math.max(icEn, d.en) : d.en;
        float boy = icBoy > 0 ? Math.max(icBoy, d.boy) : d.boy;
        return kur(c, d, t, v, ac, en, boy);
    }

    /** AppWidgetHostView'un varsayılan widget dolgusu (dp; [yatay toplam, dikey toplam]). */
    private static int[] dolguDp(Context c) {
        android.graphics.Rect r = android.appwidget.AppWidgetHostView.getDefaultPaddingForWidget(c,
                new ComponentName(c, TumVakitlerWidget.class), null);
        float d = c.getResources().getDisplayMetrics().density;
        return new int[] {Math.round((r.left + r.right) / d), Math.round((r.top + r.bottom) / d)};
    }

    /** API 31+: {@code OPTION_APPWIDGET_SIZES} (başlatıcının bildirdiği gerçek boyutlar, dp). */
    @SuppressWarnings("deprecation")
    private static List<SizeF> boyutlar(Bundle secenek) {
        List<SizeF> sonuc = new ArrayList<>();
        if (secenek == null || Build.VERSION.SDK_INT < 31) return sonuc;
        ArrayList<SizeF> l = Build.VERSION.SDK_INT >= 33
                ? secenek.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF.class)
                : secenek.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
        if (l != null) for (SizeF s : l) if (s != null && s.getWidth() > 0 && s.getHeight() > 0) sonuc.add(s);
        return sonuc;
    }

    /**
     * Sığan düzenlerden boyuta (öklid) en yakın olanı; hiçbiri sığmazsa en küçüğü. Android 12+ başlatıcısının
     * boyut haritasından seçim kuralına benzer; ek olarak Kalan'ın geniş düzeni yalnız en/boy ≥ 1,8 kutuda seçilir
     * (4×1, 4×2 → geniş; 2×2, 4×4 → büyük).
     */
    static Duzen sec(Duzen[] duzenler, float en, float boy) {
        Duzen secilen = null;
        float enIyi = Float.MAX_VALUE;
        for (Duzen d : duzenler) {
            float de = en - d.en, db = boy - d.boy;
            if (de < 0 || db < 0 || (d.tip == T_KALAN_GENIS && en < 1.8f * boy)) continue;
            float u = de * de + db * db;
            if (u < enIyi) {
                enIyi = u;
                secilen = d;
            }
        }
        return secilen != null ? secilen : duzenler[0];
    }

    /** Bütün widget'ları yeniden kurar. Döner: toplam widget sayısı. */
    static int hepsiniGuncelle(Context c, WidgetVerisi v) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return 0;
        Tema t = tema(c, Ayar.p(c));
        PendingIntent ac = Bildirimler.uygulamayiAc(c, 2);
        int n = 0;
        n += guncelle(c, m, TumVakitlerWidget.class, TUM, t, v, ac);
        n += guncelle(c, m, KalanWidget.class, KALAN, t, v, ac);
        // Dakikalık yenileme yalnız "uygulama" modunda; sistem sayacında ve kapalıda iptal (uygulama uyanmaz).
        dakikaKur(c, n > 0 && v.ok && t.sayac == M_UYGULAMA ? v.hedefMs : 0);
        return n;
    }

    private static int guncelle(Context c, AppWidgetManager m, Class<?> sinif, Duzen[] duzenler, Tema t,
                                WidgetVerisi v, PendingIntent ac) {
        int[] ids = m.getAppWidgetIds(new ComponentName(c, sinif));
        for (int id : ids) {
            try {
                m.updateAppWidget(id, kur(c, duzenler, t, v, ac, m.getAppWidgetOptions(id)));
            } catch (RuntimeException e) {
                // Başlatıcı boyutlu RemoteViews'u reddederse tek düzene düş; widget boş kalmasın.
                Zamanlayici.hata(c, "widget " + sinif.getSimpleName(), e);
                Duzen d = varsayilan(duzenler);
                m.updateAppWidget(id, kur(c, d, t, v, ac, d.en, d.boy));
            }
        }
        return ids.length;
    }

    /**
     * Sıradaki dakika sınırında (kalan sürenin dakikası değiştiğinde) widget'ları yeniden çizdirir. Uyandırmasız RTC
     * alarmı: ekran kapalıyken pil harcamaz. Kesin alarm izni varsa tam zamanında, yoksa birkaç saniye gecikmeyle.
     * {@code hedefMs = 0}: widget yok, iptal.
     */
    static void dakikaKur(Context c, long hedefMs) {
        android.app.AlarmManager am = c.getSystemService(android.app.AlarmManager.class);
        if (am == null) return;
        Intent i = new Intent(c, DakikaAlici.class).setAction(DakikaAlici.EYLEM);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (hedefMs <= 0) {
            am.cancel(pi);
            return;
        }
        long simdi = System.currentTimeMillis();
        long kalan = hedefMs - simdi;
        long an = kalan > 0 ? simdi + (kalan % 60_000 == 0 ? 60_000 : kalan % 60_000) + 50 : simdi + 60_000;
        if (Zamanlayici.kesinIzin(c)) am.setExact(android.app.AlarmManager.RTC, an, pi);
        else am.set(android.app.AlarmManager.RTC, an, pi);
    }

    static int sayi(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return 0;
        return m.getAppWidgetIds(new ComponentName(c, TumVakitlerWidget.class)).length
                + m.getAppWidgetIds(new ComponentName(c, KalanWidget.class)).length;
    }
}
