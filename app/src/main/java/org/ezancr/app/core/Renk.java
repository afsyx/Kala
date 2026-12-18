package org.ezancr.app.core;

import java.util.Locale;

/**
 * Ana renk paleti: hazır renkler ve kullanıcının eklediği renkten türetilen tonlar. Uygulama (assets/renk.js) ve
 * widget'lar aynı sonucu kullanır; renk.js bu sınıfın satır satır kopyasıdır (coreTest + coreTest/js/renk_test.js
 * iki tarafı binlerce renkte karşılaştırır).
 *
 * <p>Bir palet 10 renktir (0xRRGGBB): 0 açık vurgu, 1 koyu vurgu, 2 açık zemin, 3 açık panel, 4 koyu zemin,
 * 5 koyu panel, 6 açık vurgu metni, 7 koyu vurgu metni, 8 açık vurgu üstü yazı, 9 koyu vurgu üstü yazı.
 *
 * <p>Özel renk: vurgu, açık ve koyu temada <b>tam o renktir</b>; ton, doygunluk, açıklık değişmez.
 * Zemin ve panel aynı tonun çok açık / çok koyu, az doygun halleridir (hafif karışım). Okunaklılık rengi değiştirerek
 * değil, metnin rengini seçerek sağlanır:
 * <ul>
 *   <li>vurgu üstü yazı (dolu düğme vb.): beyaz ile koyu zeminden kontrastı yüksek olan; ikisi de
 *       {@link #EN_AZ_YAZI}'nın altındaysa siyah (her renkte beyaz ya da siyahtan biri ≥ 4,58);</li>
 *   <li>vurgu metni (vurgu renginde yazı, ince çizgi, ibre): vurgu zemine ve panele karşı en az
 *       {@link #EN_AZ_VURGU_METNI} ise vurgu; değilse o temanın ana metin rengi.</li>
 * </ul>
 * Hazır renklerde de aynı kural çalışır ve eski değerleri verir (vurgu metni = vurgu; üstü yazı açıkta beyaz,
 * koyuda koyu zemin).
 */
public final class Renk {
    private Renk() {}

    /** Vurgu renginde yazı için en az kontrast; altında o metin ana metin rengine döner (renk değişmez). */
    public static final double EN_AZ_VURGU_METNI = 3.0;
    /** Vurgu dolgusu üstündeki yazı için istenen kontrast (WCAG 4,5:1). */
    public static final double EN_AZ_YAZI = 4.5;

    /** Metin renkleri (style.css --fg / --muted): açık ve koyu tema. */
    public static final int ACIK_METIN = 0x22282A, ACIK_SOLUK = 0x5C6569, KOYU_METIN = 0xE3E6E4, KOYU_SOLUK = 0xA3AAAE;

    /**
     * Hazır renkler: [anahtar, ad, açık vurgu, koyu vurgu, açık zemin, açık panel, koyu zemin, koyu panel]. assets/
     * renk.js HAZIR ile aynı (scripts/widget_duzenleri.py karşılaştırır).
     */
    public static final String[][] HAZIR = {
            {"yesil", "Yeşil", "#3B6A5B", "#8EC0AE", "#D5EDE4", "#EEF9F5", "#061913", "#13251F"},
            {"mavi", "Mavi", "#3A5F86", "#97B6D6", "#D9E8F9", "#F0F7FE", "#0B1621", "#17212D"},
            {"mor", "Mor", "#62578A", "#B5A9D8", "#E6E3F8", "#F6F4FD", "#151220", "#211E2C"},
            {"bordo", "Bordo", "#884552", "#DBA3AC", "#F8DFE2", "#FEF3F4", "#200F12", "#2B1B1E"},
            {"kehribar", "Kehribar", "#7E5E2E", "#D5B37F", "#F1E4D2", "#FBF5ED", "#1C1306", "#281F12"},
            {"antrasit", "Antrasit", "#4C575D", "#AFB9BE", "#E0E7EB", "#F3F6F8", "#111618", "#1C2124"},
    };

    /** "#RRGGBB" biçiminde mi. */
    public static boolean gecerli(String hex) {
        return hex != null && hex.matches("#[0-9A-Fa-f]{6}");
    }

    public static int oku(String hex) {
        return Integer.parseInt(hex.substring(1), 16);
    }

    public static String yaz(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    /** "renk" ayarının paleti (10 renk, sınıf belgesine bakın): hazır anahtar, "#RRGGBB" özel renk; tanınmazsa Yeşil. */
    public static int[] palet(String ayar) {
        if (gecerli(ayar)) return turet(oku(ayar));
        String[] r = HAZIR[0];
        for (String[] h : HAZIR) if (h[0].equals(ayar)) r = h;
        int[] p = new int[6];
        for (int i = 0; i < 6; i++) p[i] = oku(r[i + 2]);
        return tamamla(p);
    }

    /** 6 renklik paleti (vurgu, zemin, panel) metin renkleriyle 10 renge tamamlar. */
    static int[] tamamla(int[] p) {
        return new int[] {p[0], p[1], p[2], p[3], p[4], p[5],
            vurguMetni(p[0], p[2], p[3], ACIK_METIN), vurguMetni(p[1], p[4], p[5], KOYU_METIN),
            ustYazi(p[0], p[4]), ustYazi(p[1], p[4])};
    }

    /** Vurgu renginde yazılacak metnin rengi: vurgu zemin ve panele karşı ≥ 3:1 ise vurgu, değilse ana metin. */
    public static int vurguMetni(int vurgu, int zemin, int panel, int anaMetin) {
        return kontrast(vurgu, zemin) >= EN_AZ_VURGU_METNI && kontrast(vurgu, panel) >= EN_AZ_VURGU_METNI
                ? vurgu : anaMetin;
    }

    /** Vurgu dolgusu üstündeki yazının rengi: beyaz ya da koyu zemin (gerekirse siyah). */
    public static int ustYazi(int vurgu, int koyuZemin) {
        double b = kontrast(vurgu, 0xFFFFFF), k = kontrast(vurgu, koyuZemin);
        if (Math.max(b, k) >= EN_AZ_YAZI) return b >= k ? 0xFFFFFF : koyuZemin;
        return b >= kontrast(vurgu, 0x000000) ? 0xFFFFFF : 0x000000;
    }

    // ------------------------------------------------------------------ Türetme (renk.js ile birebir)

    /** HSL (h derece, s ve l yüzde; tamsayı) → 0xRRGGBB. */
    public static int hsl(int h, int s, int l) {
        double S = s / 100.0, L = l / 100.0;
        double c = (1 - Math.abs(2 * L - 1)) * S;
        double x = c * (1 - Math.abs((h / 60.0) % 2 - 1));
        double m = L - c / 2;
        double r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        return (kanal(r + m) << 16) | (kanal(g + m) << 8) | kanal(b + m);
    }

    private static int kanal(double v) {
        return (int) Math.max(0, Math.min(255, Math.floor(v * 255 + 0.5)));
    }

    /** 0xRRGGBB → {h (0–359), s (0–100), l (0–100)} tamsayı. */
    public static int[] hslOku(int rgb) {
        double r = (rgb >> 16 & 255) / 255.0, g = (rgb >> 8 & 255) / 255.0, b = (rgb & 255) / 255.0;
        double mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        double l = (mx + mn) / 2, d = mx - mn, h = 0, s = 0;
        if (d > 0) {
            s = d / (1 - Math.abs(2 * l - 1));
            if (mx == r) h = 60 * (((g - b) / d) % 6);
            else if (mx == g) h = 60 * ((b - r) / d + 2);
            else h = 60 * ((r - g) / d + 4);
            if (h < 0) h += 360;
        }
        int H = (int) Math.floor(h + 0.5) % 360;
        return new int[] {H, (int) Math.floor(s * 100 + 0.5), (int) Math.floor(l * 100 + 0.5)};
    }

    /** WCAG göreli parlaklık. */
    public static double parlaklik(int rgb) {
        return 0.2126 * dogrusal(rgb >> 16 & 255) + 0.7152 * dogrusal(rgb >> 8 & 255) + 0.0722 * dogrusal(rgb & 255);
    }

    private static double dogrusal(int c) {
        double v = c / 255.0;
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    /** WCAG kontrast oranı (1–21). */
    public static double kontrast(int a, int b) {
        double x = parlaklik(a), y = parlaklik(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    // ------------------------------------------------------------------ OKLCH (algısal eşit renk uzayı; renk.js ile birebir)

    /** sRGB doğrusal bileşenden [0, 255] tam sayıya. */
    private static int srgb(double v) {
        if (v < 0) v = 0; else if (v > 1) v = 1;
        double s = v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1.0 / 2.4) - 0.055;
        return kanal(s);
    }

    /** 0xRRGGBB → OKLCH {L (0–1), C (≥0), H (0–360)}. */
    public static double[] oklchOku(int rgb) {
        double r = dogrusal(rgb >> 16 & 255), g = dogrusal(rgb >> 8 & 255), b = dogrusal(rgb & 255);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        double L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
        double a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
        double b2 = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
        double C = Math.hypot(a, b2);
        double H = Math.atan2(b2, a) * 180.0 / Math.PI;
        if (H < 0) H += 360.0;
        return new double[] {L, C, H};
    }

    private static double[] oklchDogrusal(double L, double C, double H) {
        double hr = H * Math.PI / 180.0, a = C * Math.cos(hr), b = C * Math.sin(hr);
        double l = L + 0.3963377774 * a + 0.2158037573 * b;
        double m = L - 0.1055613458 * a - 0.0638541728 * b;
        double s = L - 0.0894841775 * a - 1.2914855480 * b;
        double l3 = l * l * l, m3 = m * m * m, s3 = s * s * s;
        return new double[] {
            +4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
            -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
            -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3,
        };
    }

    private static boolean gamutIcinde(double[] rgb) {
        return rgb[0] >= 0 && rgb[0] <= 1 && rgb[1] >= 0 && rgb[1] <= 1 && rgb[2] >= 0 && rgb[2] <= 1;
    }

    /** OKLCH (L, C, H) → 0xRRGGBB; sRGB dışına taşarsa L ve H korunarak C ikili aramayla sığdırılır. */
    public static int oklch(double L, double C, double H) {
        double[] en = oklchDogrusal(L, C, H);
        if (!gamutIcinde(en)) {
            double lo = 0, hi = C;
            en = oklchDogrusal(L, 0, H);
            for (int i = 0; i < 16; i++) {
                double mid = (lo + hi) * 0.5;
                double[] r = oklchDogrusal(L, mid, H);
                if (gamutIcinde(r)) { lo = mid; en = r; } else hi = mid;
            }
        }
        return (srgb(en[0]) << 16) | (srgb(en[1]) << 8) | srgb(en[2]);
    }

    /**
     * Renklilik katsayısı (0–1): renkli bütün tonlarda (C ≥ 0,05: Yeşil, Mavi, Mor, Bordo, Kehribar ve canlı özel
     * renkler) 1,0 olur; böylece her tonda algısal renk yoğunluğu birebir aynıdır. Nötr griler (C = 0) 0 kalır,
     * Antrasit gibi çok az renkli tonlar orantılı ölçeklenir.
     */
    private static double renkGucu(double C) {
        return Math.min(1.0, C / 0.05);
    }

    // ------------------------------------------------------------------ Uygulama zemini (renk.js ile birebir)

    /** Açık temada zemin lekelerinin en düşük, koyu temada en yüksek bağıl parlaklığı. */
    public static final double ACIK_LEKE_EN_AZ = 0.60, KOYU_LEKE_EN_COK = 0.045;

    /**
     * Uygulama zemininin renkli lekeleri ve onların üstünde okunur metin renkleri: [leke 1 (rengin tonu), leke 2 (ton
     * +22°), leke 3 (ton −18°), soluk metin, vurgu metni]. OKLCH'de sabit algısal parlaklık ve chroma ile üretilir:
     * yeşil, mavi, mor, bordo, kehribar ve bütün özel renkler aynı algısal renk gücünde zemin verir; nötr griler
     * nötr kalır. Parlaklık eşiği ({@link #ACIK_LEKE_EN_AZ} / {@link #KOYU_LEKE_EN_COK}) her noktada ≥ 4,5 metin
     * kontrastını korur.
     */
    public static int[] zemin(int[] palet, boolean koyu) {
        int vurgu = koyu ? palet[1] : palet[0];
        double[] t = oklchOku(vurgu);
        double k = renkGucu(t[1]), h = t[2];
        double[] kayma = {0, 22, -18};
        double[] cHedef = koyu ? new double[] {0.078, 0.068, 0.062} : new double[] {0.068, 0.060, 0.056};
        int[] r = new int[5];
        int enKoyu = 0xFFFFFF, enAcik = 0;
        for (int i = 0; i < 3; i++) {
            double hh = ((h + kayma[i]) % 360.0 + 360.0) % 360.0;
            double cc = cHedef[i] * k;
            int c;
            if (koyu) {
                double L = 0.325;
                c = oklch(L, cc, hh);
                while (L > 0.05 && parlaklik(c) > KOYU_LEKE_EN_COK) { L -= 0.005; c = oklch(L, cc, hh); }
            } else {
                double L = 0.855;
                c = oklch(L, cc, hh);
                while (L < 0.99 && parlaklik(c) < ACIK_LEKE_EN_AZ) { L += 0.005; c = oklch(L, cc, hh); }
            }
            r[i] = c;
            if (parlaklik(c) < parlaklik(enKoyu)) enKoyu = c;
            if (parlaklik(c) > parlaklik(enAcik)) enAcik = c;
        }
        if (koyu) {
            r[3] = KOYU_SOLUK;
            int m = palet[7];
            r[4] = m != KOYU_METIN && kontrast(m, enAcik) < EN_AZ_VURGU_METNI ? KOYU_METIN : m;
        } else {
            double L = 0.46;
            int c = oklch(L, 0.026 * k, h);
            while (L > 0.10 && kontrast(c, enKoyu) < 4.6) { L -= 0.01; c = oklch(L, 0.026 * k, h); }
            r[3] = c;
            int m = palet[6];
            r[4] = m != ACIK_METIN && kontrast(m, enKoyu) < EN_AZ_VURGU_METNI ? ACIK_METIN : m;
        }
        return r;
    }

    /**
     * Widget zemini (yalnız Java): panelin üstüne vurgunun belirgin tonu (açık %14, koyu %18). Ana metin,
     * soluk metin ≥ 4,5 ve (vurguysa) vurgu metni ≥ 3 kalana kadar oran azaltılır.
     */
    public static int widgetZemin(int[] palet, boolean koyu) {
        int panel = koyu ? palet[5] : palet[3], vurgu = koyu ? palet[1] : palet[0], m = koyu ? palet[7] : palet[6];
        int ana = koyu ? KOYU_METIN : ACIK_METIN, soluk = koyu ? KOYU_SOLUK : ACIK_SOLUK;
        for (int yuzde = koyu ? 18 : 14; yuzde > 0; yuzde--) {
            int c = karistir(vurgu, panel, yuzde / 100.0);
            // Sıradaki vakit hücresi (Widgetlar: vurgu açık 0x26, koyu 0x2B saydamlıkla zeminin üstünde) da okunur kalsın.
            int h = karistir(vurgu, c, (koyu ? 0x2B : 0x26) / 255.0);
            if (okunur(c, ana, soluk, m) && okunur(h, ana, ana, m)) return c;
        }
        return panel;
    }

    private static boolean okunur(int zemin, int ana, int soluk, int vurguMetni) {
        return kontrast(ana, zemin) >= EN_AZ_YAZI && kontrast(soluk, zemin) >= EN_AZ_YAZI
                && (vurguMetni == ana || kontrast(vurguMetni, zemin) >= EN_AZ_VURGU_METNI);
    }

    /** {@code ust} rengini {@code oran} (0–1) ile {@code alt}'ın üstüne karıştırır. */
    public static int karistir(int ust, int alt, double oran) {
        int r = 0;
        for (int k = 0; k <= 16; k += 8) {
            int u = ust >> k & 255, a = alt >> k & 255;
            r |= (int) Math.round(u * oran + a * (1 - oran)) << k;
        }
        return r;
    }

    /** Özel renkten palet: vurgu iki temada da birebir; zemin/panel OKLCH'de eşit algısal tondan; metin {@link #tamamla}. */
    public static int[] turet(int rgb) {
        rgb &= 0xFFFFFF;
        double[] t = oklchOku(rgb);
        double k = renkGucu(t[1]), h = t[2];
        int acikZemin = oklch(0.925, 0.028 * k, h), acikPanel = oklch(0.972, 0.012 * k, h);
        int koyuZemin = oklch(0.195, 0.028 * k, h), koyuPanel = oklch(0.245, 0.026 * k, h);
        return tamamla(new int[] {rgb, rgb, acikZemin, acikPanel, koyuZemin, koyuPanel});
    }

    /**
     * Launcher ikonu (<activity-alias>) için {@code ayar} rengine karşılık gelen hazır anahtar: hazır renkse kendisi;
     * özel {@code #RRGGBB} renkte nötr/düşük kromalıysa {@code antrasit}, değilse OKLCH ton açısı en yakın hazır renk;
     * bilinmeyen değerde {@code yesil}.
     */
    public static String enYakinHazir(String ayar) {
        if (ayar == null) return "yesil";
        for (String[] h : HAZIR) if (h[0].equals(ayar)) return h[0];
        if (!gecerli(ayar)) return "yesil";
        double[] t = oklchOku(oku(ayar));
        if (t[1] < 0.035) return "antrasit";
        String en = "yesil";
        double enFark = 999;
        for (String[] h : HAZIR) {
            if ("antrasit".equals(h[0])) continue;
            double hh = oklchOku(oku(h[2]))[2];
            double f = Math.abs(t[2] - hh);
            if (f > 180) f = 360 - f;
            if (f < enFark) { enFark = f; en = h[0]; }
        }
        return en;
    }
}
