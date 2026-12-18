package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class IceAktarimTestleri {
    private IceAktarimTestleri() {}

    static final LocalDate B = LocalDate.of(2028, 2, 1);
    static final LocalDate S = LocalDate.of(2028, 3, 31); // 2028 artık yıl: 29 + 31 = 60 gün

    static String gecerli() {
        return SentetikVeri.json(SentetikVeri.ilceler(), B, S, true);
    }

    /** Tek ilçeli, satırları elle verilmiş JSON. */
    static String tekIlce(LocalDate bas, LocalDate bit, List<String> satirlar) {
        StringBuilder sb = new StringBuilder("{\"bicim\":\"ezan-vakit\",\"surum\":1,\"baslangic\":\"" + bas
                + "\",\"bitis\":\"" + bit + "\",\"ilceler\":[{\"id\":\"T01\",\"il\":\"İstanbul\",\"ad\":\"Kadıköy\","
                + "\"enlem\":40.99,\"boylam\":29.03,\"vakitler\":[");
        for (int i = 0; i < satirlar.size(); i++) sb.append(i > 0 ? "," : "").append('"').append(satirlar.get(i)).append('"');
        return sb.append("]}]}").toString();
    }

    static List<String> satirlar() {
        return SentetikVeri.satirlar(SentetikVeri.KADIKOY, B, S);
    }

    /** Depoya geçerli veri yükler, verilen bozuk JSON'u dener, hata ve depo değişmezliğini doğrular. */
    static VeriHatasi bozukReddedilir(String bozuk) throws Exception {
        VeriDeposu d = new VeriDeposu();
        d.iceAktar(gecerli());
        List<VakitVerisi> once = d.kumeler();
        GunlukVakitler g = d.gunluk("T01", LocalDate.of(2028, 2, 29)).get();
        VeriHatasi e = hataBekle(() -> d.iceAktar(bozuk));
        dogru(once == d.kumeler(), "depo değişmemeli (aynı anlık görüntü)");
        esit(g, d.gunluk("T01", LocalDate.of(2028, 2, 29)).get(), "29 Şubat verisi aynı kalmalı");
        return e;
    }

    static void kaydet(TestCalistirici t) {
        t.test("içe aktarım: geçerli sentetik dosya (29 Şubat dahil 60 gün, 4 ilçe, Hicri)", () -> {
            VeriDeposu d = new VeriDeposu();
            VakitVerisi v = d.iceAktar(gecerli());
            esit(60, v.gunSayisi(), "gün sayısı");
            esit(4, v.ilceler().size(), "ilçe sayısı");
            GunlukVakitler g = d.gunluk("T02", LocalDate.of(2028, 2, 29)).get();
            esit(GunlukVakitler.Kaynak.VERI, g.kaynak, "kaynak");
            esit(SentetikVeri.MOTOR.hesapla(SentetikVeri.CANKAYA, LocalDate.of(2028, 2, 29)).get().saat(Vakit.AKSAM),
                    g.saat(Vakit.AKSAM), "29 Şubat Akşam");
            dogru(g.hicri != null && !g.hicri.yaklasik, "Hicri veriden");
            dogru(!d.gunluk("T02", LocalDate.of(2028, 4, 1)).isPresent(), "aralık dışı → veri yok");
            dogru(!d.gunluk("YOK", LocalDate.of(2028, 3, 1)).isPresent(), "bilinmeyen ilçe → veri yok");
            esit(LocalDate.of(2028, 3, 31), d.sonGun("T02").get(), "son gün");
        });
        t.test("içe aktarım: kesik (yarım) JSON mevcut veriyi bozmaz", () -> {
            String g = gecerli();
            VeriHatasi e = bozukReddedilir(g.substring(0, g.length() / 2));
            dogru(e.getMessage().startsWith("JSON okunamadı"), e.getMessage());
        });
        t.test("içe aktarım: bozuk/yanlış dosyalar reddedilir, mesajlar Türkçe", () -> {
            dogru(bozukReddedilir("[1,2,3]").getMessage().contains("vakit verisi değil"), "dizi");
            dogru(bozukReddedilir("{\"a\":1}").getMessage().contains("\"bicim\""), "biçim");
            dogru(bozukReddedilir(gecerli().replace("\"surum\": 1", "\"surum\": 2")).getMessage().contains("sürüm 2"),
                    "sürüm");
            dogru(bozukReddedilir(gecerli().replace("\"bitis\": \"2028-03-31\"", "\"bitis\": \"2028-01-31\""))
                    .getMessage().contains("önce"), "bitiş < başlangıç");
            dogru(bozukReddedilir(gecerli().replace("\"bitis\": \"2028-03-31\"", "\"bitis\": \"2028-02-30\""))
                    .getMessage().contains("geçerli bir tarih değil"), "30 Şubat");
            dogru(bozukReddedilir(gecerli().replace("\"bitis\": \"2028-03-31\"", "\"bitis\": \"2032-03-31\""))
                    .getMessage().contains("çok uzun"), "çok uzun aralık");
            dogru(bozukReddedilir(gecerli().replace("\"id\": \"T02\"", "\"id\": \"T01\"")).getMessage()
                    .contains("iki kez"), "yinelenen ilçe");
            dogru(bozukReddedilir(gecerli().replace("\"enlem\": 39.92", "\"enlem\": 139.92")).getMessage()
                    .contains("enlem"), "enlem");
        });
        t.test("içe aktarım: eksik gün (29 Şubat atlanmış) reddedilir", () -> {
            List<String> s = new java.util.ArrayList<>(satirlar());
            s.remove(28); // 2028-02-29
            VeriHatasi e = bozukReddedilir(tekIlce(B, S, s));
            dogru(e.getMessage().contains("59 günlük vakit var") && e.getMessage().contains("60 gün"), e.getMessage());
        });
        t.test("içe aktarım: fazla gün reddedilir", () -> {
            List<String> s = new java.util.ArrayList<>(satirlar());
            s.add(s.get(s.size() - 1));
            bozukReddedilir(tekIlce(B, S, s));
        });
        t.test("içe aktarım: sıralama ihlali (İkindi > Akşam) reddedilir, yer bilgisiyle", () -> {
            List<String> s = new java.util.ArrayList<>(satirlar());
            String[] p = s.get(10).split(" ");
            String gecici = p[3];
            p[3] = p[4];
            p[4] = gecici;
            s.set(10, String.join(" ", p));
            VeriHatasi e = bozukReddedilir(tekIlce(B, S, s));
            dogru(e.getMessage().contains("İstanbul / Kadıköy (T01), 2028-02-11") && e.getMessage().contains("sırasız"),
                    e.getMessage());
        });
        t.test("içe aktarım: 00:00 İmsak ve aynı dakikada iki vakit reddedilir", () -> {
            List<String> s = new java.util.ArrayList<>(satirlar());
            s.set(0, "00:00" + s.get(0).substring(5));
            dogru(bozukReddedilir(tekIlce(B, S, s)).getMessage().contains("sırasız"), "00:00");
            List<String> s2 = new java.util.ArrayList<>(satirlar());
            String[] p = s2.get(5).split(" ");
            p[2] = p[1];
            s2.set(5, String.join(" ", p));
            dogru(bozukReddedilir(tekIlce(B, S, s2)).getMessage().contains("sırasız"), "eşit vakit");
        });
        t.test("içe aktarım: satır biçimi bozuk (24:10, 5:08, eksik vakit) reddedilir", () -> {
            for (String kotu : Arrays.asList("06:00 07:30 12:30 15:00 17:30 24:10", "5:08 07:30 12:30 15:00 17:30 19:00",
                    "06:00 07:30 12:30 15:00 17:30", "06:00 07:30 12:30 15:00 17:30 19:00 ")) {
                List<String> s = new java.util.ArrayList<>(satirlar());
                s.set(3, kotu);
                dogru(bozukReddedilir(tekIlce(B, S, s)).getMessage().contains("okunamadı"), kotu);
            }
        });
        t.test("içe aktarım: ardışık günlerde aşırı değişim (bozuk ayrıştırma) reddedilir", () -> {
            List<String> s = new java.util.ArrayList<>(satirlar());
            String[] p = s.get(20).split(" ");
            int ogle = GunlukVakitler.saatOku(p[2]) + 9;
            p[2] = GunlukVakitler.saatYaz(ogle);
            s.set(20, String.join(" ", p));
            VeriHatasi e = bozukReddedilir(tekIlce(B, S, s));
            dogru(e.getMessage().contains("Öğle vakti") && e.getMessage().contains("9 dakika"), e.getMessage());
        });
        t.test("içe aktarım: Hicri dizisi eksik ya da atlamalı reddedilir", () -> {
            String g = gecerli();
            int i = g.indexOf("\"hicri\": [") + "\"hicri\": [".length();
            int j = g.indexOf(", ", i);
            dogru(bozukReddedilir(g.substring(0, i) + g.substring(j + 2)).getMessage().contains("\"hicri\" listesinde 59"),
                    "eksik Hicri gün");
            String atlamali = g.substring(i + 1, i + 11); // 2. gün = 1. günün aynısı: ilerlemiyor
            dogru(HicriTarih.oku(atlamali) != null, "ilk Hicri okunur");
            int k = g.indexOf('"', j + 2);
            String g2 = g.substring(0, k + 1) + atlamali + g.substring(k + 11);
            dogru(bozukReddedilir(g2).getMessage().contains("Hicri tarih"), "atlamalı Hicri");
        });
        t.test("içe aktarım: çok sayıda hata en fazla 20 maddede toplanır", () -> {
            List<String> s = new java.util.ArrayList<>(satirlar());
            for (int i = 0; i < 40; i++) s.set(i, "xx");
            VeriHatasi e = bozukReddedilir(tekIlce(B, S, s));
            esit(VeriHatasi.EN_FAZLA, e.ayrintilar().size(), "madde sayısı");
            dogru(e.getMessage().contains("en az 20 sorun"), e.getMessage());
        });
        t.test("depo: iki yıl ayrı dosyalar birlikte tutulur, yenisi çakışan günlerde geçerli", () -> {
            VeriDeposu d = new VeriDeposu();
            List<Ilce> bir = Collections.singletonList(SentetikVeri.KADIKOY);
            d.iceAktar(SentetikVeri.json(bir, LocalDate.of(2027, 12, 1), LocalDate.of(2027, 12, 31), false));
            // Yeni dosya 2027-12-31'i de kapsıyor ama Öğle farklı (elle +1 dk).
            List<String> s = SentetikVeri.satirlar(SentetikVeri.KADIKOY, LocalDate.of(2027, 12, 31), LocalDate.of(2028, 1, 31));
            String[] p = s.get(0).split(" ");
            p[2] = GunlukVakitler.saatYaz(GunlukVakitler.saatOku(p[2]) + 1);
            s.set(0, String.join(" ", p));
            d.iceAktar(tekIlce(LocalDate.of(2027, 12, 31), LocalDate.of(2028, 1, 31), s));
            esit(2, d.kumeler().size(), "iki küme");
            dogru(d.gunluk("T01", LocalDate.of(2027, 12, 15)).isPresent(), "eski dosyanın günü duruyor");
            esit(p[2], d.gunluk("T01", LocalDate.of(2027, 12, 31)).get().saat(Vakit.OGLE), "çakışan gün yeni dosyadan");
            dogru(d.gunluk("T01", LocalDate.of(2028, 1, 31)).isPresent(), "yeni dosyanın günü");
            // Eskisini tamamen örten dosya eskisini düşürür.
            d.iceAktar(SentetikVeri.json(bir, LocalDate.of(2027, 11, 1), LocalDate.of(2028, 2, 1), false));
            esit(1, d.kumeler().size(), "örtülen kümeler bırakıldı");
        });
    }
}
