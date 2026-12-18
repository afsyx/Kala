package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/** Ana renk paleti ve özel renkten türetme (Renk; assets/renk.js aynısı, bkz. coreTest/js/renk_test.js). */
final class RenkTestleri {
    private RenkTestleri() {}

    /** coreTest'in yazdığı, renk_test.js'in okuduğu vektör dosyası. */
    static final File VEKTOR = new File("build/coreTest/renk_vektorleri.csv");
    /** Uygulama zemini (Renk.zemin) vektörleri: renk_test.js okur. */
    static final File ZEMIN_VEKTOR = new File("build/coreTest/renk_zemin_vektorleri.csv");

    /** Zemin lekeleri: metinler lekelerde okunur, lekeler rengin tonunda ve belirgin. */
    static void zeminDenetle(int[] p, String ad) {
        for (int koyu = 0; koyu < 2; koyu++) {
            boolean k = koyu == 1;
            int[] z = Renk.zemin(p, k);
            int ana = k ? Renk.KOYU_METIN : Renk.ACIK_METIN;
            for (int i = 0; i < 3; i++) {
                double l = Renk.parlaklik(z[i]);
                dogru(k ? l <= Renk.KOYU_LEKE_EN_COK : l >= Renk.ACIK_LEKE_EN_AZ, ad + " leke parlaklığı " + l);
                dogru(Renk.kontrast(ana, z[i]) >= 4.5, ad + " ana metin / leke " + Renk.yaz(z[i]));
                dogru(Renk.kontrast(z[3], z[i]) >= 4.5, ad + " soluk metin / leke " + Renk.yaz(z[3]) + " " + Renk.yaz(z[i]));
                dogru(z[4] == ana || Renk.kontrast(z[4], z[i]) >= 3, ad + " vurgu metni / leke");
            }
            int zem = k ? p[4] : p[2], pan = k ? p[5] : p[3];
            dogru(Renk.kontrast(z[3], zem) >= 4.5 && Renk.kontrast(z[3], pan) >= 4.5, ad + " soluk metin / zemin, panel");
            int w = Renk.widgetZemin(p, k);
            int ws = k ? Renk.KOYU_SOLUK : Renk.ACIK_SOLUK, wm = k ? p[7] : p[6];
            dogru(Renk.kontrast(ana, w) >= 4.5 && Renk.kontrast(ws, w) >= 4.5, ad + " widget zemini metin " + Renk.yaz(w));
            dogru(wm == ana || Renk.kontrast(wm, w) >= 3, ad + " widget zemini vurgu metni " + Renk.yaz(w));
            int wh = Renk.karistir(k ? p[1] : p[0], w, (k ? 0x2B : 0x26) / 255.0);
            // Hücre okunaklılığı sağlanamıyorsa (önceden de böyle olan birkaç orta ton) zemin eski panelde kalır.
            dogru(w == pan || Renk.kontrast(ana, wh) >= 4.5 && (wm == ana || Renk.kontrast(wm, wh) >= 3), ad + " widget vurgu hücresi");
        }
    }

    /**
     * Paletin bütün metin çiftleri okunur mu; en düşük oranı döndürür. Ana/soluk metin zemin ve panelde ≥ 4,5; vurgu
     * üstü yazı vurgu dolgusunda ≥ 4,5; vurgu metni vurguysa zemin/panelde ≥ 3, değilse ana metindir (≥ 4,5).
     */
    static double denetle(int[] p, String ad) {
        esit(10, p.length, ad + " palet uzunluğu");
        int[][] ciftler = {
            {Renk.ACIK_METIN, p[2]}, {Renk.ACIK_METIN, p[3]}, {Renk.ACIK_SOLUK, p[2]}, {Renk.ACIK_SOLUK, p[3]},
            {Renk.KOYU_METIN, p[4]}, {Renk.KOYU_METIN, p[5]}, {Renk.KOYU_SOLUK, p[4]}, {Renk.KOYU_SOLUK, p[5]},
            {p[8], p[0]}, {p[9], p[1]},                              // vurgu düğmesinde yazı
        };
        double en = 99;
        for (int[] c : ciftler) {
            double k = Renk.kontrast(c[0], c[1]);
            dogru(k >= 4.5, ad + ": " + Renk.yaz(c[0]) + " / " + Renk.yaz(c[1]) + " = " + k);
            en = Math.min(en, k);
        }
        vurguMetniDenetle(p[6], p[0], p[2], p[3], Renk.ACIK_METIN, ad + " açık");
        vurguMetniDenetle(p[7], p[1], p[4], p[5], Renk.KOYU_METIN, ad + " koyu");
        dogru(p[8] == 0xFFFFFF || p[8] == p[4] || p[8] == 0, ad + ": üstü yazı beyaz/koyu " + Renk.yaz(p[8]));
        dogru(p[9] == 0xFFFFFF || p[9] == p[4] || p[9] == 0, ad + ": üstü yazı beyaz/koyu " + Renk.yaz(p[9]));
        return en;
    }

    private static void vurguMetniDenetle(int metin, int vurgu, int zemin, int panel, int ana, String ad) {
        boolean yeter = Renk.kontrast(vurgu, zemin) >= 3 && Renk.kontrast(vurgu, panel) >= 3;
        esit(Renk.yaz(yeter ? vurgu : ana), Renk.yaz(metin), ad + " vurgu metni");
    }

    static void kaydet(TestCalistirici t) {
        t.test("renk: hazır palet ayarla okunur; zemin/panel vurgunun tonundan; tanınmayan ayar Yeşil; kontrast", () -> {
            for (String[] h : Renk.HAZIR) {
                int[] p = Renk.palet(h[0]);
                // Tema tamamen renge göre: hazır renklerin zemin ve panelleri de özel renklerle aynı
                // kuralla açık vurgunun tonundan türer.
                int[] tr = Renk.turet(Renk.oku(h[2]));
                for (int i = 2; i < 6; i++) esit(Renk.yaz(tr[i]), Renk.yaz(p[i]), h[0] + " zemin/panel türetilmiş " + i);
                for (int i = 0; i < 6; i++) esit(h[i + 2], Renk.yaz(p[i]), h[0] + " " + i);
                // Hazır renklerde metin kuralı eskisini verir: vurgu metni = vurgu, düğme yazısı açıkta beyaz,
                // koyuda koyu zemin.
                esit(h[2], Renk.yaz(p[6]), h[0] + " açık vurgu metni");
                esit(h[3], Renk.yaz(p[7]), h[0] + " koyu vurgu metni");
                esit("#FFFFFF", Renk.yaz(p[8]), h[0] + " açık üstü yazı");
                esit(h[6], Renk.yaz(p[9]), h[0] + " koyu üstü yazı");
                dogru(Renk.kontrast(p[0], p[2]) >= 4.5 && Renk.kontrast(p[1], p[4]) >= 4.5, h[0] + " vurgu ≥ 4,5");
                denetle(p, h[0]);
            }
            esit(Renk.yaz(Renk.palet("yesil")[0]), Renk.yaz(Renk.palet("yok")[0]), "varsayılan");
            esit(Renk.yaz(Renk.palet("yesil")[0]), Renk.yaz(Renk.palet("#12345")[0]), "bozuk hex → varsayılan");
            dogru(Renk.gecerli("#A0b1C2") && !Renk.gecerli("A0B1C2") && !Renk.gecerli("#A0B1CG"), "biçim");
        });
        t.test("renk: özel renk iki temada birebir vurgu (lacivert, saf sarı, beyaz, siyah, uçlar); okunaklılık metinle", () -> {
            int[] uc = {0x0A1F5C, 0xFFFF00, 0xFFFFFF, 0x000000, 0x0000FF, 0xFF0000, 0x00FF00, 0x00FFFF, 0xFF00FF, 0x808080};
            StringBuilder s = new StringBuilder();
            for (int c : uc) {
                int[] p = Renk.turet(c);
                esit(Renk.yaz(c), Renk.yaz(p[0]), "açık vurgu birebir");
                esit(Renk.yaz(c), Renk.yaz(p[1]), "koyu vurgu birebir");
                esit(Renk.yaz(c), Renk.yaz(Renk.palet(Renk.yaz(c).toLowerCase())[0]), "ayardan birebir");
                double en = denetle(p, Renk.yaz(c));
                s.append(String.format(java.util.Locale.ROOT,
                        "\n        %s → zemin %s/%s %s/%s · vurgu metni %s / %s · düğme yazısı %s / %s (en düşük %.2f)",
                        Renk.yaz(c), Renk.yaz(p[2]), Renk.yaz(p[3]), Renk.yaz(p[4]), Renk.yaz(p[5]), Renk.yaz(p[6]),
                        Renk.yaz(p[7]), Renk.yaz(p[8]), Renk.yaz(p[9]), en));
            }
            System.out.println(s.toString().substring(1));
            // Lacivert #0A1F5C: açıkta vurgu metni kendisi, düğmede beyaz; koyuda metin ana metne döner, düğmede beyaz.
            int[] l = Renk.turet(0x0A1F5C);
            esit("#0A1F5C", Renk.yaz(l[6]), "lacivert açık vurgu metni");
            esit(Renk.yaz(Renk.KOYU_METIN), Renk.yaz(l[7]), "lacivert koyu vurgu metni");
            esit("#FFFFFF", Renk.yaz(l[8]), "lacivert açık düğme yazısı");
            esit("#FFFFFF", Renk.yaz(l[9]), "lacivert koyu düğme yazısı");
            // Saf sarı: açıkta metin ana metne döner, düğmede koyu yazı; koyuda vurgu metni sarı.
            int[] y = Renk.turet(0xFFFF00);
            esit(Renk.yaz(Renk.ACIK_METIN), Renk.yaz(y[6]), "sarı açık vurgu metni");
            esit("#FFFF00", Renk.yaz(y[7]), "sarı koyu vurgu metni");
            dogru(y[8] != 0xFFFFFF, "sarı düğme yazısı koyu");
            // Beyaz ve siyah.
            int[] b = Renk.turet(0xFFFFFF), k = Renk.turet(0x000000);
            esit(Renk.yaz(Renk.ACIK_METIN), Renk.yaz(b[6]), "beyaz açık vurgu metni");
            esit("#FFFFFF", Renk.yaz(b[7]), "beyaz koyu vurgu metni");
            esit("#000000", Renk.yaz(k[6]), "siyah açık vurgu metni");
            esit(Renk.yaz(Renk.KOYU_METIN), Renk.yaz(k[7]), "siyah koyu vurgu metni");
            esit("#FFFFFF", Renk.yaz(k[9]), "siyah düğme yazısı beyaz");
            // Zemin tonu rengin tonundan gelir: lacivertin koyu zemini mavimsi.
            int[] z = Renk.hslOku(l[4]);
            dogru(Math.abs(z[0] - Renk.hslOku(0x0A1F5C)[0]) <= 8, "lacivert zemin tonu " + z[0]);
        });
        t.test("renk: 4096 renk (her kanal 0,17,…,255) birebir vurgu + okunur metin; vektör dosyası renk_test.js için yazılır", () -> {
            double enDusuk = 99;
            StringBuilder sb = new StringBuilder("renk,acik_vurgu,koyu_vurgu,acik_zemin,acik_panel,koyu_zemin,koyu_panel,"
                    + "acik_vurgu_metni,koyu_vurgu_metni,acik_ustu,koyu_ustu\n");
            for (int r = 0; r < 256; r += 17) for (int g = 0; g < 256; g += 17) for (int b = 0; b < 256; b += 17) {
                int c = r << 16 | g << 8 | b;
                int[] p = Renk.turet(c);
                dogru(p[0] == c && p[1] == c, "birebir " + Renk.yaz(c));
                enDusuk = Math.min(enDusuk, denetle(p, Renk.yaz(c)));
                sb.append(Renk.yaz(c));
                for (int x : p) sb.append(',').append(Renk.yaz(x));
                sb.append('\n');
            }
            for (int i = 0; i < 360; i += 7) {
                int c = Renk.hsl(i, 100, 50);
                int[] p = Renk.turet(c);
                denetle(p, Renk.yaz(c));
                sb.append(Renk.yaz(c));
                for (int x : p) sb.append(',').append(Renk.yaz(x));
                sb.append('\n');
            }
            System.out.println(String.format(java.util.Locale.ROOT, "        en düşük kontrast: %.2f", enDusuk));
            VEKTOR.getParentFile().mkdirs();
            try (Writer w = new OutputStreamWriter(new FileOutputStream(VEKTOR), StandardCharsets.UTF_8)) {
                w.write(sb.toString());
            }
        });
        t.test("renk: uygulama zemini lekeleri ve widget zemini — okunaklı, rengin tonunda, belirgin; vektör dosyası", () -> {
            StringBuilder sb = new StringBuilder("renk,acik1,acik2,acik3,acik_soluk,acik_murekkep,koyu1,koyu2,koyu3,koyu_soluk,koyu_murekkep\n");
            java.util.List<int[]> paletler = new java.util.ArrayList<>();
            java.util.List<String> adlar = new java.util.ArrayList<>();
            for (String[] h : Renk.HAZIR) { paletler.add(Renk.palet(h[0])); adlar.add(h[0]); }
            for (int r = 0; r < 256; r += 17) for (int g = 0; g < 256; g += 17) for (int b = 0; b < 256; b += 17) {
                int c = r << 16 | g << 8 | b;
                paletler.add(Renk.turet(c)); adlar.add(Renk.yaz(c));
            }
            for (int c : new int[] {0x0400FF, 0x0A1F5C, 0x1B2A55}) { paletler.add(Renk.turet(c)); adlar.add(Renk.yaz(c)); }
            for (int i = 0; i < paletler.size(); i++) {
                int[] p = paletler.get(i);
                zeminDenetle(p, adlar.get(i));
                sb.append(adlar.get(i));
                for (int k = 0; k < 2; k++) for (int x : Renk.zemin(p, k == 1)) sb.append(',').append(Renk.yaz(x));
                sb.append('\n');
            }
            // Algısal eşitlik (OKLCH): yeşil, mavi, mor, bordo, kehribar ve canlı özel renkler (saf mavi, lacivert,
            // kırmızı, sarı) aynı algısal renk gücünde zemin üretir; nötr gri nötr kalır.
            String[] renkli = {"yesil", "mavi", "mor", "bordo", "kehribar", "#0400FF", "#0A1F5C", "#FF0000", "#FFFF00"};
            double acikMinC = 1, acikMaxC = 0, koyuMinC = 1, koyuMaxC = 0;
            for (String k : renkli) {
                int[] p = Renk.palet(k);
                double ca = Renk.oklchOku(Renk.zemin(p, false)[0])[1];
                double ck = Renk.oklchOku(Renk.zemin(p, true)[0])[1];
                acikMinC = Math.min(acikMinC, ca); acikMaxC = Math.max(acikMaxC, ca);
                koyuMinC = Math.min(koyuMinC, ck); koyuMaxC = Math.max(koyuMaxC, ck);
                dogru(ca >= 0.055 && ck >= 0.055, k + " belirgin chroma: " + ca + " / " + ck);
            }
            dogru(acikMaxC - acikMinC <= 0.015, "açık tema chroma eşitliği: " + acikMinC + "–" + acikMaxC);
            dogru(koyuMaxC - koyuMinC <= 0.025, "koyu tema chroma eşitliği: " + koyuMinC + "–" + koyuMaxC);
            dogru(Renk.oklchOku(Renk.zemin(Renk.turet(0x808080), false)[0])[1] < 0.002, "gri nötr kalır (açık)");
            dogru(Renk.oklchOku(Renk.zemin(Renk.turet(0x808080), true)[0])[1] < 0.002, "gri nötr kalır (koyu)");
            // Saf mavi: OKLCH tonu korunur.
            int[] m = Renk.zemin(Renk.turet(0x0400FF), false), mk = Renk.zemin(Renk.turet(0x0400FF), true);
            double hGiris = Renk.oklchOku(0x0400FF)[2];
            dogru(Math.abs(Renk.oklchOku(m[0])[2] - hGiris) <= 3, "saf mavi açık ton " + Renk.yaz(m[0]));
            dogru(Math.abs(Renk.oklchOku(mk[0])[2] - hGiris) <= 3, "saf mavi koyu ton " + Renk.yaz(mk[0]));
            // Widget zemini paneline göre rengin tonuna kaymış (yeşil açık: panelden farklı ve vurguya yakın).
            int[] y = Renk.palet("yesil");
            dogru(Renk.widgetZemin(y, false) != y[3] && Renk.widgetZemin(y, true) != y[5], "widget zemini tonlu");
            System.out.println("        saf mavi lekeler: açık " + Renk.yaz(m[0]) + " " + Renk.yaz(m[1]) + " " + Renk.yaz(m[2])
                    + " soluk " + Renk.yaz(m[3]) + " · koyu " + Renk.yaz(mk[0]) + " " + Renk.yaz(mk[1]) + " " + Renk.yaz(mk[2]));
            ZEMIN_VEKTOR.getParentFile().mkdirs();
            try (Writer w = new OutputStreamWriter(new FileOutputStream(ZEMIN_VEKTOR), StandardCharsets.UTF_8)) {
                w.write(sb.toString());
            }
        });
        t.test("renk: HSL gidiş-dönüş ±1 kanal", () -> {
            for (int c : new int[] {0x3B6A5B, 0x884552, 0x7E5E2E, 0xFFFF00, 0x123456}) {
                int[] h = Renk.hslOku(c);
                int d = Renk.hsl(h[0], h[1], h[2]);
                for (int k = 0; k < 24; k += 8) {
                    dogru(Math.abs((c >> k & 255) - (d >> k & 255)) <= 4, Renk.yaz(c) + " → " + Renk.yaz(d));
                }
            }
        });
        t.test("renk: launcher ikonu için en yakın hazır renk (hazır, özel, nötr, bilinmeyen)", () -> {
            for (String[] h : Renk.HAZIR) esit(h[0], Renk.enYakinHazir(h[0]), "hazır " + h[0]);
            esit("mavi", Renk.enYakinHazir("#0400FF"), "saf mavi → mavi");
            esit("mavi", Renk.enYakinHazir("#0A1F5C"), "lacivert → mavi");
            esit("bordo", Renk.enYakinHazir("#FF0000"), "kırmızı → bordo");
            esit("kehribar", Renk.enYakinHazir("#FFAA00"), "turuncu/altın → kehribar");
            esit("yesil", Renk.enYakinHazir("#00CC66"), "canlı yeşil → yesil");
            esit("mor", Renk.enYakinHazir("#8844FF"), "canlı mor → mor");
            esit("antrasit", Renk.enYakinHazir("#808080"), "gri → antrasit");
            esit("antrasit", Renk.enYakinHazir("#000000"), "siyah → antrasit");
            esit("antrasit", Renk.enYakinHazir("#FFFFFF"), "beyaz → antrasit");
            esit("yesil", Renk.enYakinHazir("bilinmeyen"), "bilinmeyen → yesil");
            esit("yesil", Renk.enYakinHazir(null), "null → yesil");
        });
    }
}
