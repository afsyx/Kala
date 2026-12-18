package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.dogru;
import static org.ezancr.app.core.TestCalistirici.esit;
import static org.ezancr.app.core.TestCalistirici.yakin;

/** Kıble hesabı testleri. */
final class KibleTestleri {

    private KibleTestleri() {
    }

    /**
     * Bağımsız kontrol: büyük daire formülü yerine 3B vektörlerle. Birim küre üzerinde P (konum) ve K (Kâbe);
     * K'nın P'deki teğet düzleme izdüşümü d = K − (P·K)P büyük dairenin P'deki yönüdür. Yön açısı d'nin yerel
     * Kuzey (N) ve Doğu (E) birim vektörlerine izdüşümünden atan2(d·E, d·N) ile bulunur.
     */
    static double vektorYon(double enlem, double boylam, double hEnlem, double hBoylam) {
        double f = Math.toRadians(enlem), l = Math.toRadians(boylam);
        double hf = Math.toRadians(hEnlem), hl = Math.toRadians(hBoylam);
        double[] p = {Math.cos(f) * Math.cos(l), Math.cos(f) * Math.sin(l), Math.sin(f)};
        double[] k = {Math.cos(hf) * Math.cos(hl), Math.cos(hf) * Math.sin(hl), Math.sin(hf)};
        double pk = p[0] * k[0] + p[1] * k[1] + p[2] * k[2];
        double[] d = {k[0] - pk * p[0], k[1] - pk * p[1], k[2] - pk * p[2]};
        double[] e = {-Math.sin(l), Math.cos(l), 0};
        double[] n = {-Math.sin(f) * Math.cos(l), -Math.sin(f) * Math.sin(l), Math.cos(f)};
        double de = d[0] * e[0] + d[1] * e[1] + d[2] * e[2];
        double dn = d[0] * n[0] + d[1] * n[1] + d[2] * n[2];
        double a = Math.toDegrees(Math.atan2(de, dn));
        return a < 0 ? a + 360 : a;
    }

    static void kaydet(TestCalistirici t) {
        // Türkiye şehirleri: [ad, enlem, boylam, alt sınır, üst sınır]. Aralıklar kaba coğrafyadan: Kâbe güneyde ve
        // (boylam < 39,8° ise) doğuda → 90°–180°; boylam > 39,8° ise batıda → 180°–270°.
        Object[][] sehirler = {
            {"İstanbul", 41.0082, 28.9784, 145.0, 160.0},
            {"Ankara", 39.9334, 32.8597, 150.0, 165.0},
            {"İzmir", 38.4237, 27.1428, 140.0, 155.0},
            {"Antalya", 36.8969, 30.7133, 145.0, 160.0},
            {"Edirne", 41.6771, 26.5557, 140.0, 155.0},
            {"Trabzon", 41.0015, 39.7178, 175.0, 182.0},
            {"Erzurum", 39.9043, 41.2679, 180.0, 190.0},
            {"Van", 38.5012, 43.3730, 185.0, 200.0},
            {"Gaziantep", 37.0662, 37.3833, 165.0, 178.0},
        };

        t.test("kıble: Türkiye şehirleri bağımsız vektör yöntemiyle aynı (±0,01°) ve beklenen aralıkta", () -> {
            for (Object[] s : sehirler) {
                double en = (Double) s[1], bo = (Double) s[2];
                double a = Kible.kibleAcisi(en, bo);
                double v = vektorYon(en, bo, Kible.KABE_ENLEM, Kible.KABE_BOYLAM);
                yakin(v, a, 0.01, s[0] + " vektör kontrolü");
                dogru(a >= (Double) s[3] && a <= (Double) s[4], s[0] + " aralık dışı: " + a);
            }
        });

        t.test("kıble: düzlem atan2(Δlon, Δlat) ile aynı değil (İstanbul > 0,5°, Londra > 5°)", () -> {
            double[][] yerler = {{41.0082, 28.9784, 0.5}, {51.5074, -0.1278, 5.0}};
            for (double[] y : yerler) {
                double duz = Kible.normalize(Math.toDegrees(
                        Math.atan2(Kible.KABE_BOYLAM - y[1], Kible.KABE_ENLEM - y[0])));
                double f = Math.abs(Kible.fark(Kible.kibleAcisi(y[0], y[1]), duz));
                dogru(f > y[2], "düzlem formülüne çok yakın: " + f);
            }
        });

        t.test("kıble: aynı boylamda kuzeyde 180°, güneyde 0°; doğu/batı ayna simetrisi", () -> {
            yakin(180.0, Kible.kibleAcisi(41.0, Kible.KABE_BOYLAM), 1e-9, "kuzeyden");
            yakin(0.0, Kible.kibleAcisi(-10.0, Kible.KABE_BOYLAM), 1e-9, "güneyden");
            for (double d : new double[] {1, 7.5, 20, 60}) {
                double bati = Kible.kibleAcisi(38.0, Kible.KABE_BOYLAM - d);
                double dogu = Kible.kibleAcisi(38.0, Kible.KABE_BOYLAM + d);
                yakin(360.0, bati + dogu, 1e-9, "simetri d=" + d);
            }
        });

        t.test("kıble: ilkYon ters yönü — ekvatorda doğuya giderken 90°, geri dönerken 270°", () -> {
            yakin(90.0, Kible.ilkYon(0, 10, 0, 20), 1e-9, "doğu");
            yakin(270.0, Kible.ilkYon(0, 20, 0, 10), 1e-9, "batı");
            // Genel durumda büyük daire ilk yönü ile dönüş yönü 180° farklı değildir (ayrık meridyen yakınsaması);
            // ama dönüş yönü vektör yöntemiyle de aynı çıkmalı.
            double geri = Kible.ilkYon(Kible.KABE_ENLEM, Kible.KABE_BOYLAM, 41.0082, 28.9784);
            yakin(vektorYon(Kible.KABE_ENLEM, Kible.KABE_BOYLAM, 41.0082, 28.9784), geri, 0.01, "Kâbe→İstanbul");
            dogru(geri > 315 && geri < 345, "Kâbe→İstanbul kuzeybatı olmalı: " + geri);
        });

        t.test("fark: en kısa işaretli fark; 359°↔1° geçişi ±2°, ters tur yok", () -> {
            yakin(2.0, Kible.fark(1, 359), 1e-9, "359→1");
            yakin(-2.0, Kible.fark(359, 1), 1e-9, "1→359");
            yakin(0.0, Kible.fark(0, 360), 1e-9, "0/360");
            yakin(10.0, Kible.fark(370, 0), 1e-9, "370");
            yakin(-10.0, Kible.fark(-10, 0), 1e-9, "-10");
            yakin(-180.0, Kible.fark(180, 0), 1e-9, "tam karşı: -180");
            yakin(179.0, Kible.fark(179, 0), 1e-9, "179");
            for (int h = 0; h < 720; h += 7) {
                for (int m = -360; m < 720; m += 11) {
                    double f = Kible.fark(h, m);
                    dogru(f >= -180 && f < 180, "aralık: " + h + "," + m + " → " + f);
                    yakin(0.0, Kible.fark(m + f, h), 1e-9, "m+f=h: " + h + "," + m);
                }
            }
        });

        t.test("açılmış (unwrapped) dönüş: 358°→2° arası salınımda toplam dönüş küçük kalır", () -> {
            double[] dizi = {358, 359, 0, 1, 2, 1, 0, 359, 358, 359, 0, 1};
            double acilmis = dizi[0], onceki = dizi[0], enBuyukAdim = 0;
            for (int i = 1; i < dizi.length; i++) {
                double adim = Kible.fark(dizi[i], onceki);
                enBuyukAdim = Math.max(enBuyukAdim, Math.abs(adim));
                acilmis += adim;
                onceki = dizi[i];
                yakin(Kible.normalize(acilmis), dizi[i], 1e-9, "açılmış açı mod 360 = ham açı");
            }
            dogru(enBuyukAdim <= 1.0 + 1e-9, "adım > 1°: " + enBuyukAdim);
            yakin(361.0, acilmis, 1e-9, "son açılmış değer (358 + 3)");
        });

        t.test("yumuşatıcı: 359 ile 1 arası gidip gelince ~0 (180 değil)", () -> {
            Kible.Yumusatici y = new Kible.Yumusatici(0.3);
            double v = 0;
            for (int i = 0; i < 50; i++) v = y.ekle(i % 2 == 0 ? 359 : 1);
            dogru(Math.abs(Kible.fark(v, 0)) < 1.0, "beklenen ~0, gelen " + v);
        });

        t.test("yumuşatıcı: 350°→10° kısa yoldan (0° üzerinden) gider, 180° yakınına uğramaz", () -> {
            Kible.Yumusatici y = new Kible.Yumusatici(0.2);
            y.ekle(350);
            double onceki = 350;
            for (int i = 0; i < 60; i++) {
                double v = y.ekle(10);
                double adim = Kible.fark(v, onceki);
                dogru(adim >= -1e-9, "geri adım: " + adim);
                dogru(Math.abs(Kible.fark(v, 0)) <= 10.0 + 1e-9, "0° çevresinden çıktı: " + v);
                onceki = v;
            }
            yakin(10.0, onceki, 0.05, "hedefe yakınsar");
            double tek = new Kible.Yumusatici(0.5).ekle(123.4);
            yakin(123.4, tek, 1e-9, "ilk örnek aynen");
            dogru(Double.isNaN(new Kible.Yumusatici(1).deger()), "boşken NaN");
        });

        t.test("hizalama: 3° içinde hizalı, 5°'yi aşınca çıkar (histerezis), 0/360 sınırında da", () -> {
            Kible.Hizalama h = new Kible.Hizalama();
            esit(false, h.guncelle(150, 160), "10° uzak");
            esit(false, h.guncelle(156.5, 160), "3,5° uzak");
            esit(true, h.guncelle(157.5, 160), "2,5°");
            esit(true, h.guncelle(155.5, 160), "4,5° (histerezis içinde)");
            esit(false, h.guncelle(154.5, 160), "5,5°");
            esit(true, h.guncelle(358.5, 1), "358,5 ↔ 1: 2,5°");
            esit(true, h.guncelle(4.5, 0.5), "4°");
        });

        t.test("parazit: 78 µT üstünde açılır, 72 altında kapanır; şiddet hesabı", () -> {
            Kible.Parazit p = new Kible.Parazit();
            yakin(50.0, Kible.Parazit.siddet(30, 40, 0), 1e-9, "3-4-5");
            esit(false, p.guncelle(48), "normal");
            esit(false, p.guncelle(78), "78 sınır");
            esit(true, p.guncelle(95), "95");
            esit(true, p.guncelle(74), "74 (histerezis)");
            esit(false, p.guncelle(70), "70");
        });

        t.test("coğrafi yön: manyetik + doğu sapması, sarma", () -> {
            yakin(5.5, Kible.cografiYon(359.5, 6.0), 1e-9, "359,5 + 6");
            yakin(355.0, Kible.cografiYon(1.0, -6.0), 1e-9, "1 − 6");
            yakin(0.0, Kible.normalize(-1e-15), 1e-9, "negatif sıfıra çok yakın");
            dogru(Kible.normalize(-1e-15) < 360.0, "360'a eşit olmamalı");
        });
    }
}
