package org.ezancr.app.core;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Uygulamanın çevrimdışı astronomik namaz vakti motoru.
 *
 * <p>Yöntem özeti:
 * <ol>
 *   <li><b>Güneş konumu</b> ({@link #gunes}): gün başına tek değerlendirme (00:00 UT, ΔT = 0, 1900.0 epoğu). Ortalama
 *       boylam/anomali polinomları, 4 harmonikli merkez denklemi, küçük boylam düzeltmesi, 6 terimli (güneş ve düğüm)
 *       eğiklik nutasyonu. Sonuç: sapma açısı δ (radyan) ve zaman denklemi E (dakika; sağ açıklık {@code atan2} ile).</li>
 *   <li><b>Saat açıları</b> ({@link #ham}): öğle = 12 + saat farkı − boylam/15 (saat) − E; diğer vakitler güneş
 *       yüksekliklerinin saat açısından: İmsak −18°, Güneş/Akşam −0,833° (atmosferik kırılma + Güneş yarıçapı), İkindi
 *       arctan(1/(1+tan|φ−δ|)), Yatsı profil açısı (−17°). Arccos argümanı [−1, 1]'e kırpılır.</li>
 *   <li><b>Temkin + yuvarlama</b>: profil temkini dakika olarak eklenir, en yakın dakikaya (yarım yukarı) yuvarlanır,
 *       1440 ile normalize edilir.</li>
 * </ol>
 * Bütün trigonometri {@link StrictMath} ile, 64 bit {@code double}: her cihazda bit düzeyinde aynı sonuç.
 *
 * <p>Kapsam: Türkiye ilçeleri (enlem 35,9°–42,0° K). Kutup koruması profil bayrağıyla yönetilir (Türkiye profilinde
 * kapalı).
 */
public final class VakitMotoru implements VakitKaynagi {

    /** Bölgesel profil: Yatsı açısı, 6 temkin (dakika), kutup kuralları. */
    public static final class Profil {
        public final double yatsiAcisi;
        private final double[] temkin;
        public final boolean kutupKurallari;

        public Profil(double yatsiAcisi, double[] temkin, boolean kutupKurallari) {
            if (temkin.length != 6) throw new IllegalArgumentException("6 temkin gerekir");
            this.yatsiAcisi = yatsiAcisi;
            this.temkin = temkin.clone();
            this.kutupKurallari = kutupKurallari;
        }

        public double temkin(Vakit v) {
            return temkin[v.ordinal()];
        }

        /** Türkiye profili (2025 ve sonrası): Güneş/Akşam ±7,00 dk; Öğle +4,98 (= 0,083 sa), İkindi +4,02 (= 0,067 sa). */
        public static final Profil TURKIYE = new Profil(-17.0, new double[] {0, -7.00, 4.98, 4.02, 7.00, 0}, false);
        /** Türkiye profili (2024 ve öncesi): Güneş/Akşam ±7,02 dk (= ±0,117 sa). */
        public static final Profil TURKIYE_2024 = new Profil(-17.0, new double[] {0, -7.02, 4.98, 4.02, 7.02, 0}, false);
        /** Genel standart küresel profil (yüksek enlem 1/7 gece korumalı). */
        public static final Profil GLOBAL_STD = new Profil(-17.0, new double[] {0, -7, 5, 4, 7, 0}, true);

        /** Türkiye profili, yıla göre (2024 ve öncesi ±7,02; 2025 ve sonrası ±7,00). */
        public static Profil turkiye(int yil) {
            return yil <= 2024 ? TURKIYE_2024 : TURKIYE;
        }
    }

    public static final ZoneId TURKIYE = ZoneId.of("Europe/Istanbul");

    private final IlceKatalogu katalog;
    private final Istisnalar istisnalar;

    public VakitMotoru(IlceKatalogu katalog, Istisnalar istisnalar) {
        this.katalog = katalog;
        this.istisnalar = istisnalar == null ? Istisnalar.BOS : istisnalar;
    }

    @Override
    public Optional<GunlukVakitler> gunluk(String ilceId, LocalDate tarih) {
        Optional<Ilce> i = katalog.bul(ilceId);
        if (!i.isPresent()) return Optional.empty();
        return hesapla(i.get(), tarih);
    }

    /** Verilen ilçe/şehir için bölgesel profil + saat dilimi + istisna tablosu. */
    public Optional<GunlukVakitler> hesapla(Ilce ilce, LocalDate tarih) {
        Profil profil = ilce.turkiyeMi() ? Profil.turkiye(tarih.getYear()) : Profil.GLOBAL_STD;
        double fark = saatFarki(tarih, ilce.zoneId());
        int[] d = dakikalar(ilce.enlem, ilce.boylam, fark, tarih, profil);
        istisnalar.uygula(ilce.id, tarih, d);
        if (!GunlukVakitler.siraliMi(d)) return Optional.empty();
        return Optional.of(new GunlukVakitler(ilce.id, tarih, d, null, GunlukVakitler.Kaynak.MOTOR));
    }

    /** Türkiye'nin o tarihteki UTC farkı (saat). 2016 Eylül'den beri sabit +3; öncesi EET/EEST. */
    public static double saatFarki(LocalDate tarih) {
        return saatFarki(tarih, TURKIYE);
    }

    /** Verilen saat diliminin o tarihteki UTC farkı (saat; DST geçişlerini içerir). */
    public static double saatFarki(LocalDate tarih, ZoneId bolge) {
        return bolge.getRules().getOffset(tarih.atTime(LocalTime.NOON).atZone(bolge).toInstant())
                .getTotalSeconds() / 3600.0;
    }

    /** Yuvarlanmış vakitler: gece yarısından itibaren dakika, [0, 1440). */
    public static int[] dakikalar(double enlem, double boylam, double saatFarki, LocalDate tarih, Profil p) {
        double[] t = ham(enlem, boylam, saatFarki, tarih, p);
        int[] d = new int[6];
        for (int k = 0; k < 6; k++) d[k] = yuvarla(t[k]);
        return d;
    }

    /** Yarım yukarı en yakın dakika, 1440 ile normalize. */
    public static int yuvarla(double dakika) {
        long m = (long) StrictMath.floor(dakika + 0.5);
        return (int) (((m % 1440) + 1440) % 1440);
    }

    /** Temkin eklenmiş, yuvarlanmamış vakitler (dakika, yerel gece yarısından). */
    public static double[] ham(double enlem, double boylam, double saatFarki, LocalDate tarih, Profil p) {
        double[] g = gunes(tarih.getYear(), tarih.getMonthValue(), tarih.getDayOfMonth());
        return gun(g[0], g[1], enlem, boylam, saatFarki, p);
    }

    // ------------------------------------------------------------------------------------- Primitive 1: güneş

    private static double mod360(double x) {
        return ((x % 360.0) + 360.0) % 360.0;
    }

    private static double rad(double x) {
        return x * (StrictMath.PI / 180.0);
    }

    private static double deg(double x) {
        return x * (180.0 / StrictMath.PI);
    }

    /** 00:00 UT'de güneş: {δ (radyan), E (dakika)}. */
    public static double[] gunes(int yil, int ay, int gun) {
        int y = yil, m = ay;
        if (m <= 2) {
            y -= 1;
            m += 12;
        }
        int a = Math.floorDiv(y, 100);
        int b = 2 - a + Math.floorDiv(a, 4);
        double jd = StrictMath.floor(365.25 * (y + 4716)) + StrictMath.floor(30.6001 * (m + 1)) + gun + b - 1524.5;
        double t = (jd - 2415020.0) / 36525.0;
        double t2 = t * t, t3 = t2 * t;

        double l0 = mod360(279.69668 + 36000.76892 * t + 0.0003025 * t2);
        double ma = mod360(358.47583 + 35999.04975 * t - 0.000150 * t2 - 0.0000033 * t3);
        double om = mod360(259.18 - 1934.142 * t);
        double l0r = rad(l0), mr = rad(ma), omr = rad(om);

        double c = (1.919460 - 0.004789 * t - 0.000014 * t2) * StrictMath.sin(mr)
                + (0.020094 - 0.000100 * t) * StrictMath.sin(2 * mr)
                + 0.0004272 * StrictMath.sin(3 * mr)
                + 0.00000494 * StrictMath.sin(4 * mr);
        double lambda = mod360(l0 + c + (0.01835 + 0.02713 * StrictMath.sin(omr)) / 3600.0);
        double dEps = (9.2025 * StrictMath.cos(omr) + 0.6410 * StrictMath.cos(2 * l0r)
                - 0.0938 * StrictMath.cos(2 * omr) + 0.0224 * StrictMath.cos(2 * l0r + mr)
                - 0.00494 * StrictMath.cos(2 * l0r - mr) + 0.0054 * StrictMath.cos(mr)) / 3600.0;
        double eps = 23.45229757 - 0.0130125 * t - 0.00000164 * t2 + 0.000000503 * t3 + dEps;

        double er = rad(eps), lr = rad(lambda);
        double delta = StrictMath.asin(StrictMath.sin(er) * StrictMath.sin(lr));
        double alfa = mod360(deg(StrictMath.atan2(StrictMath.cos(er) * StrictMath.sin(lr), StrictMath.cos(lr))));
        double e = 4.0 * (mod360(l0 - 0.00555715 - alfa + 180.0) - 180.0);
        return new double[] {delta, e};
    }

    // ------------------------------------------------------------------------------------- Primitive 2: gün

    private static double kosinus(double hr, double fr, double delta) {
        return (StrictMath.sin(hr) - StrictMath.sin(fr) * StrictMath.sin(delta))
                / (StrictMath.cos(fr) * StrictMath.cos(delta));
    }

    /** Saat açısı (dakika) — arccos argümanı [−1, 1]'e kırpılır. */
    private static double saatAcisi(double hr, double fr, double delta) {
        double c = kosinus(hr, fr, delta);
        if (c > 1) c = 1;
        if (c < -1) c = -1;
        return 4.0 * deg(StrictMath.acos(c));
    }

    /** 6 vakit (dakika, temkinli, yuvarlanmamış). */
    public static double[] gun(double delta, double e, double enlem, double boylam, double saatFarki, Profil p) {
        double fr = rad(enlem);
        double t0 = (12.0 + saatFarki - boylam / 15.0) * 60.0 - e;
        double hGun = saatAcisi(rad(-0.833), fr, delta);
        double[] t = new double[6];
        t[0] = t0 - saatAcisi(rad(-18.0), fr, delta) + p.temkin[0];
        double gunesAst = t0 - hGun + p.temkin[1];
        t[2] = t0 + p.temkin[2];
        double fark = StrictMath.abs(fr - delta);
        if (fark < StrictMath.PI / 2) {
            double hIk = StrictMath.atan(1.0 / (1.0 + StrictMath.tan(fark)));
            t[3] = t0 + saatAcisi(hIk, fr, delta) + p.temkin[3];
        } else {
            t[3] = t[2];
        }
        double aksamAst = t0 + hGun + p.temkin[4];
        t[5] = t0 + saatAcisi(rad(p.yatsiAcisi), fr, delta) + p.temkin[5];
        t[1] = gunesAst;
        t[4] = aksamAst;
        if (p.kutupKurallari) {
            t[1] = StrictMath.min(StrictMath.max(gunesAst, t[2] - 570.0), t[2] - 150.0);
            t[4] = StrictMath.min(StrictMath.max(aksamAst, t[2] + 150.0), t[2] + 570.0);
            double gece = StrictMath.max(0.0, 1440.0 - (t[4] - t[1]));
            if (kosinus(rad(-18.0), fr, delta) <= -1.0 || t[0] < 0.0) {
                t[0] = StrictMath.max(0.0, t[1] - gece / 7.0);
            }
            if (kosinus(rad(p.yatsiAcisi), fr, delta) <= -1.0 || t[5] >= 1439.5) {
                t[5] = StrictMath.min(1439.0, t[4] + gece / 7.0);
            }
            if (enlem < 0) {
                if (kosinus(rad(-18.0), fr, delta) >= 1.0) t[0] = t[1];
                if (kosinus(rad(p.yatsiAcisi), fr, delta) >= 1.0) t[5] = t[4];
            }
        }
        return t;
    }
}
