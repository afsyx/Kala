package org.ezancr.app.core;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Hicri takvim için astronomik ay başı motoru (gömülü tablo yok).
 *
 * <p>Kural (1978 İstanbul Rü'yet-i Hilâl ve 2016 İstanbul Hicri Takvim Birliği Kongresi kriteri): yeni ay, Miladi
 * D gününde (D−1 akşamı) başlar, eğer kavuşumdan sonra jeosantrik Güneş–Ay açısının 8°'ye ulaştığı an D 00:00 UT'den
 * önce ya da ona eşitse (kural 1); değilse, kavuşum Wellington'da (Yeni Zelanda) D sabahı imsaktan (−18°) önceyse ve
 * D−1 akşamı Amerika anakarası batı kıyısında güneş batarken bir noktada açı ≥ 8° ve Ay'ın kırılmalı topos merkezli
 * yüksekliği ≥ 5° ise (kural 2). Aksi halde ay ertesi gün başlar.
 *
 * <p>Formüller Meeus, <i>Astronomical Algorithms</i> (2. bs.) Bölüm 12, 22, 25, 47, 49 ve Espenak–Meeus ΔT'dir.
 * Bütün trigonometri {@link StrictMath} ile yapılır (her cihazda aynı sonuç). Ay başları bellekte tutulur
 * ({@link #ayBasi(long)}); ay başına ilk hesap birkaç ms sürer.
 */
public final class HicriMotoru {
    private HicriMotoru() {}

    private static final double DEG = StrictMath.PI / 180.0;
    private static final double RAD = 180.0 / StrictMath.PI;
    /** Unix günü 0 (1970-01-01 00:00 UT) Julian günü. */
    private static final double JD_UNIX = 2440587.5;
    /** Ay indisi 0 = 1 Şevval 1420 (Ocak 2000 yeni ayı). */
    static final long CAPA = (1420 - 1) * 12L + (10 - 1);
    private static final double ORT_AY = 29.530588861;
    private static final double ORT_YENIAY_2000 = 2451550.09766;

    private static double mod360(double x) {
        return ((x % 360.0) + 360.0) % 360.0;
    }

    private static double wrap180(double x) {
        return mod360(x + 180.0) - 180.0;
    }

    private static double sin(double d) {
        return StrictMath.sin(d * DEG);
    }

    private static double cos(double d) {
        return StrictMath.cos(d * DEG);
    }

    private static double clamp1(double x) {
        return x < -1 ? -1 : (x > 1 ? 1 : x);
    }

    /** ΔT = TT − UT (saniye), Espenak–Meeus. */
    static double deltaT(double jdUt) {
        double y = 2000.0 + (jdUt - 2451545.0) / 365.25;
        if (y < 2005) {
            double t = y - 2000;
            return 63.86 + 0.3345 * t - 0.060374 * t * t + 0.0017275 * t * t * t + 0.000651814 * t * t * t * t;
        }
        if (y < 2050) {
            double t = y - 2000;
            return 62.92 + 0.32217 * t + 0.005589 * t * t;
        }
        double u = (y - 1820) / 100;
        return -20.0 + 32.0 * u * u - 0.5628 * (2150 - y);
    }

    /** Güneş konumu: {dpsi, eps, sunLon, sunRa, sunDec, gast, T} (derece, T=J2000 yüzyılı). */
    static double[] gunes(double jdUt) {
        double T = (jdUt + deltaT(jdUt) / 86400.0 - 2451545.0) / 36525.0;
        double T2 = T * T, T3 = T2 * T;
        double om = mod360(125.04452 - 1934.136261 * T + 0.0020708 * T2 + T3 / 450000.0);
        double lsM = mod360(280.4665 + 36000.7698 * T);
        double lmM = mod360(218.3165 + 481267.8813 * T);
        double dpsi = (-17.20 * sin(om) - 1.32 * sin(2 * lsM) - 0.23 * sin(2 * lmM) + 0.21 * sin(2 * om)) / 3600.0;
        double deps = (9.20 * cos(om) + 0.57 * cos(2 * lsM) + 0.10 * cos(2 * lmM) - 0.09 * cos(2 * om)) / 3600.0;
        double eps = 23.439291111 - (46.8150 * T + 0.00059 * T2 - 0.001813 * T3) / 3600.0 + deps;
        double l0 = mod360(280.46646 + 36000.76983 * T + 0.0003032 * T2);
        double ms = mod360(357.52911 + 35999.05029 * T - 0.0001537 * T2);
        double c = (1.914602 - 0.004817 * T - 0.000014 * T2) * sin(ms)
                + (0.019993 - 0.000101 * T) * sin(2 * ms) + 0.000289 * sin(3 * ms);
        double sunLon = mod360(l0 + c + dpsi - 20.4898 / 3600.0);
        double sunRa = mod360(StrictMath.atan2(cos(eps) * sin(sunLon), cos(sunLon)) * RAD);
        double sunDec = StrictMath.asin(sin(eps) * sin(sunLon)) * RAD;
        double tu = (jdUt - 2451545.0) / 36525.0;
        double gmst = mod360(280.46061837 + 360.98564736629 * (jdUt - 2451545.0)
                + 0.000387933 * tu * tu - tu * tu * tu / 38710000.0);
        double gast = mod360(gmst + dpsi * cos(eps));
        return new double[] {dpsi, eps, sunLon, sunRa, sunDec, gast, T};
    }

    // Meeus Tablo 47.A: LR_K paketli (D,M,M',F)+4 nibble, LR_V {Σl [1e-6°], Σr [0,001 km]}
    private static final short[] LR_K = {
        17492, 25652, 25668, 17508, 17732, 17478, 25636, 25396, 25684, 25412, 17716, 21572, 17748, 25666, 17494,
        17490, -31692, 17524, -31708, 25908, 25924, 21556, 21828, 25428, 25700, -31676, 25620, 17700, 25654, 25380,
        21588, 25156, 17764, 17988, 25140, 25682, 25670, -31948, 17510, 29748, 25940, -31964, 17972, 26164, 25892,
        25410, -31660, 17540, -31932, 21540, 25922, 17506, 21844, 29732, -31724, 25444, 18004, 21812, 25716, 25650
    };
    // Meeus Tablo 47.A: ilk 17 satır (34 katsayı) int, kalan 43 satır (86 katsayı) short aralığında
    private static final int[] LR_V0 = {
        6288774, -20905355, 1274027, -3699111, 658314, -2955968, 213618, -569925, -185116, 48888, -114332, -3149,
        58793, 246158, 57066, -152138, 53322, -170733, 45758, -204586, -40923, -129620, -34720, 108743, -30383, 104755,
        15327, 10321, -12528, 0, 10980, 79661, 10675, -34782
    };
    private static final short[] LR_V1 = {
        10034, -23210, 8548, -21636, -7888, 24208, -6766, 30824,
        -5163, -8379, 4987, -16675, 4036, -12831, 3994, -10445, 3861, -11650, 3665, 14403, -2689, -7003, -2602, 0,
        2390, 10056, -2348, 6322, 2236, -9884, -2120, 5751, -2069, 0, 2048, -4950, -1773, 4130, -1595, 0, 1215, -3958,
        -1110, 0, -892, 3258, -810, 2616, 759, -1897, -713, -2117, -700, 2354, 691, 0, 596, 0, 549, -1423, 537, -1117,
        520, -1571, -487, -1739, -399, 0, -381, -4421, 351, 0, -340, 0, 330, 0, 327, 0, -323, 1165, 299, 0, 294, 0, 0, 8752
    };
    // Meeus Tablo 47.B: B_K paketli (D,M,M',F)+4 nibble, B_V Σb [1e-6°] (ilk 6 int, kalan 54 short)
    private static final short[] B_K = {
        17477, 17493, 17491, 25667, 25653, 25651, 25669, 17509, 25683, 17507, 25411, 25635, 25685, 25923, 25397,
        25413, 25395, 17715, -31693, 17733, 17479, 17717, 21573, 17749, 17747, 17731, 21571, 17525, -31677, -31691,
        17489, -31707, 25665, 25699, 25427, 25637, 17523, 25701, 25619, 25909, 25925, -31675, 25429, 25155, 17495,
        25939, 21827, 21829, 17699, 25907, 21589, 25379, 17765, -31709, -31949, 21587, -31661, 21555, -31933, 25157
    };
    private static final int[] B_V0 = {5128122, 280602, 277693, 173237, 55413, 46271};
    private static final short[] B_V1 = {
        32573, 17198, 9266, 8822, 8216, 4324, 4200, -3359, 2463,
        2211, 2065, -1870, 1828, -1794, -1749, -1565, -1491, -1475, -1410, -1344, -1335, 1107, 1021, 833,
        777, 671, 607, 596, 491, -451, 439, 422, 421, -366, -351, 331, 315, 302, -283,
        -229, 223, 223, -220, -220, -185, 181, -177, 176, 166, -164, 132, -119, 115, 107
    };

    private static double ef(int pk, double e) {
        int m1 = Math.abs(((pk >> 8) & 15) - 4);
        return m1 == 0 ? 1 : (m1 == 1 ? e : e * e);
    }

    private static double aci(int pk, double d, double m, double mp, double f) {
        return (((pk >> 12) & 15) - 4) * d + (((pk >> 8) & 15) - 4) * m
                + (((pk >> 4) & 15) - 4) * mp + ((pk & 15) - 4) * f;
    }

    /**
     * Güneş ve Ay: {elongGeo, dlon, moonRa, moonDec, moonHp, gast, sunRa, sunDec} (derece). dlon = Ay − Güneş
     * boylamı (−180…180).
     */
    static double[] gunesAy(double jdUt) {
        double[] g = gunes(jdUt);
        double dpsi = g[0], eps = g[1], sunLon = g[2], sunRa = g[3], sunDec = g[4], T = g[6];
        double T2 = T * T, T3 = T2 * T, T4 = T3 * T;
        double lp = mod360(218.3164477 + 481267.88123421 * T - 0.0015786 * T2 + T3 / 538841.0 - T4 / 65194000.0);
        double d = mod360(297.8501921 + 445267.1114034 * T - 0.0018819 * T2 + T3 / 545868.0 - T4 / 113065000.0);
        double m = mod360(357.5291092 + 35999.0502909 * T - 0.0001536 * T2 + T3 / 24490000.0);
        double mp = mod360(134.9633964 + 477198.8675055 * T + 0.0087414 * T2 + T3 / 69699.0 - T4 / 14712000.0);
        double f = mod360(93.2720950 + 483202.0175233 * T - 0.0036539 * T2 - T3 / 3526000.0 + T4 / 863310000.0);
        double a1 = mod360(119.75 + 131.849 * T);
        double a2 = mod360(53.09 + 479264.290 * T);
        double a3 = mod360(313.45 + 481266.484 * T);
        double e = 1.0 - 0.002516 * T - 0.0000074 * T2;
        double sumL = 0, sumR = 0, sumB = 0;
        for (int i = 0; i < LR_K.length; i++) {
            int pk = LR_K[i] & 0xFFFF, k2 = i * 2;
            double e1 = ef(pk, e), a = aci(pk, d, m, mp, f);
            sumL += (k2 < LR_V0.length ? LR_V0[k2] : LR_V1[k2 - LR_V0.length]) * e1 * sin(a);
            sumR += (k2 + 1 < LR_V0.length ? LR_V0[k2 + 1] : LR_V1[k2 + 1 - LR_V0.length]) * e1 * cos(a);
            int bpk = B_K[i] & 0xFFFF;
            sumB += (i < B_V0.length ? B_V0[i] : B_V1[i - B_V0.length]) * ef(bpk, e) * sin(aci(bpk, d, m, mp, f));
        }
        sumL += 3958 * sin(a1) + 1962 * sin(lp - f) + 318 * sin(a2);
        sumB += -2235 * sin(lp) + 382 * sin(a3) + 175 * sin(a1 - f) + 175 * sin(a1 + f)
                + 127 * sin(lp - mp) - 115 * sin(lp + mp);
        double moonLon = mod360(lp + sumL / 1e6 + dpsi);
        double moonLat = sumB / 1e6;
        double moonDist = 385000.56 + sumR / 1000.0;
        double moonHp = StrictMath.asin(6378.14 / moonDist) * RAD;
        double moonRa = mod360(StrictMath.atan2(sin(moonLon) * cos(eps) - StrictMath.tan(moonLat * DEG) * sin(eps),
                cos(moonLon)) * RAD);
        double moonDec = StrictMath.asin(sin(moonLat) * cos(eps) + cos(moonLat) * sin(eps) * sin(moonLon)) * RAD;
        double elong = StrictMath.acos(clamp1(sin(sunDec) * sin(moonDec)
                + cos(sunDec) * cos(moonDec) * cos(moonRa - sunRa))) * RAD;
        return new double[] {elong, wrap180(moonLon - sunLon), moonRa, moonDec, moonHp, g[5], sunRa, sunDec};
    }

    /**
     * Güneşin {@code h0} yüksekliğinden geçtiği an (4 Newton adımı). {@code aksam}: batı (+H) ya da doğu (−H).
     * Güneş o yüksekliğe hiç ulaşmıyorsa NaN.
     */
    static double gunesAni(double jd, double lat, double lon, double h0, boolean aksam) {
        for (int i = 0; i < 4; i++) {
            double[] g = gunes(jd);
            double cosH = (sin(h0) - sin(lat) * sin(g[4])) / (cos(lat) * cos(g[4]));
            if (Math.abs(cosH) > 1) return Double.NaN;
            double hs = StrictMath.acos(cosH) * RAD;
            if (!aksam) hs = -hs;
            jd += wrap180(hs - wrap180(g[5] + lon - g[3])) / 360.985647;
        }
        return jd;
    }

    /** C−1 akşamı (lat, lon)'da güneş batarken açı ≥ 8° ve Ay'ın kırılmalı topos merkezli yüksekliği ≥ 5° mi. */
    static boolean batistaGorunur(double jdC, double lat, double lon) {
        double jd = gunesAni((jdC - 0.25) - lon / 360.0, lat, lon, -0.8333333333333334, true);
        if (Double.isNaN(jd)) return false;
        double[] a = gunesAy(jd);
        if (a[0] < 8.0) return false;
        double moonRa = a[2], moonDec = a[3], moonHp = a[4], gast = a[5];
        double hm = gast + lon - moonRa;
        double sinHm = sin(lat) * sin(moonDec) + cos(lat) * cos(moonDec) * cos(hm);
        double xm = sin(lat) * cos(moonDec) * cos(hm) - cos(lat) * sin(moonDec);
        double ym = cos(moonDec) * sin(hm);
        double zm = sinHm - sin(moonHp);
        double alt = StrictMath.asin(clamp1(zm / StrictMath.sqrt(xm * xm + ym * ym + zm * zm))) * RAD;
        double ref = alt > -1.0 ? (1.02 / StrictMath.tan((alt + 10.3 / (alt + 5.11)) * DEG)) / 60.0 : 0.0;
        return alt + ref >= 5.0;
    }

    /** Amerika anakarası batı kıyısı (enlem×10, boylam×10), kuzeyden güneye. */
    private static final short[] KIYI = {
        650, -1654, 620, -1661, 600, -1650, 580, -1585, 560, -1610, 550, -1630, 548, -1305, 500, -1275,
        480, -1247, 400, -1244, 360, -1219, 325, -1171, 280, -1152, 240, -1110, 200, -1057, 160, -980,
        120, -870, 100, -859, 80, -830, 40, -775, 0, -801, -47, -813, -120, -772, -180, -710,
        -240, -706, -340, -720, -460, -756, -540, -730, -559, -673
    };

    /** Kıyıda verilen enlemin boylamı (doğrusal ara değer; Alaska / Britanya Kolumbiyası arası basamak 54,9°). */
    static double kiyiBoylami(double lat) {
        if (lat >= 54.9 && lat <= 55.0) return -163.0;
        if (lat < 54.9 && lat > 54.8) return -130.5;
        for (int i = 0; i + 3 < KIYI.length; i += 2) {
            double u0 = KIYI[i] / 10.0, u1 = KIYI[i + 1] / 10.0, a0 = KIYI[i + 2] / 10.0, a1 = KIYI[i + 3] / 10.0;
            if (KIYI[i] == 550) continue; // basamak: 55,0 → 54,8 arası yukarıda
            if (lat <= u0 && lat >= a0) {
                return u1 + (a1 - u1) * (lat - u0) / (a0 - u0);
            }
        }
        return Double.NaN;
    }

    /** k. kavuşum (jd, UT): Meeus 49.1 ortalama yeni aydan dlon = 0'a kiriş yöntemi. */
    static double kavusum(long k) {
        double x0 = ORT_YENIAY_2000 + ORT_AY * k;
        double f0 = gunesAy(x0)[1];
        double x1 = x0 + 0.05;
        double f1 = gunesAy(x1)[1];
        for (int i = 0; i < 10 && Math.abs(f1) >= 1e-6; i++) {
            double x2 = x1 - f1 * (x1 - x0) / (f1 - f0);
            x0 = x1;
            f0 = f1;
            x1 = x2;
            f1 = gunesAy(x1)[1];
        }
        return x1;
    }

    /** Kavuşumdan sonra jeosantrik açının ilk 8°'ye ulaştığı an (ikiye bölme, 26 adım). */
    static double ilkSekizDerece(double jdConj) {
        double lo = jdConj + 0.25, hi = jdConj + 1.50;
        while (gunesAy(lo)[0] >= 8.0) lo -= 0.25;
        while (gunesAy(hi)[0] < 8.0) hi += 0.5;
        for (int i = 0; i < 26; i++) {
            double mid = (lo + hi) / 2;
            if (gunesAy(mid)[0] >= 8.0) hi = mid;
            else lo = mid;
        }
        return hi;
    }

    private static final ConcurrentHashMap<Long, Long> ONBELLEK = new ConcurrentHashMap<>();

    /** k. ayın (0 = 1 Şevval 1420) ilk günü, Unix günü (LocalDate.toEpochDay). Önbellekli. */
    public static long ayBasi(long k) {
        Long v = ONBELLEK.get(k);
        if (v != null) return v;
        long s = hesapla(k);
        ONBELLEK.put(k, s);
        return s;
    }

    /** Önbelleği kullanmadan hesaplar (ölçüm ve test için). */
    static long hesapla(long k) {
        double jdConj = kavusum(k);
        double jdFv = ilkSekizDerece(jdConj);
        long edC = (long) StrictMath.floor(jdFv - JD_UNIX);
        double jdC = JD_UNIX + edC;
        double offH = (jdFv - jdC) * 24.0;
        if (offH <= 0.0) return edC;
        if (offH < 10.0) {
            double fecr = gunesAni(jdC - 0.25, -41.2865, 174.7762, -18.0, false);
            if (!Double.isNaN(fecr) && jdConj < fecr) {
                for (int lat = -55; lat <= 65; lat++) {
                    if (batistaGorunur(jdC, lat, kiyiBoylami(lat))) return edC;
                }
            }
        }
        return edC + 1;
    }

    /** Hicri yıl/ay → ay indisi k. */
    public static long ayIndisi(int hy, int hm) {
        return (hy - 1) * 12L + (hm - 1) - CAPA;
    }

    /** Miladi gün (Unix günü) → {yıl, ay, gün}. */
    public static int[] hicri(long gun) {
        long k = StrictMath.round((JD_UNIX + gun - ORT_YENIAY_2000) / ORT_AY);
        while (gun < ayBasi(k)) k--;
        while (gun >= ayBasi(k + 1)) k++;
        long m = k + CAPA;
        return new int[] {(int) Math.floorDiv(m, 12) + 1, Math.floorMod(m, 12) + 1, (int) (gun - ayBasi(k)) + 1};
    }

    /** Hicri tarih → Miladi gün (Unix günü). Geçersizse IllegalArgumentException. */
    public static long miladi(int hy, int hm, int hd) {
        if (hm < 1 || hm > 12) throw new IllegalArgumentException("ay: " + hm);
        long k = ayIndisi(hy, hm);
        long s0 = ayBasi(k);
        if (hd < 1 || hd > ayBasi(k + 1) - s0) throw new IllegalArgumentException("gün: " + hd);
        return s0 + hd - 1;
    }

    /** Ayın gün sayısı (29 ya da 30). */
    public static int ayUzunlugu(int hy, int hm) {
        long k = ayIndisi(hy, hm);
        return (int) (ayBasi(k + 1) - ayBasi(k));
    }
}
