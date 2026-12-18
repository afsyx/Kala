package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

/** Köprü servisi (VakitServisi, gerçek gömülü katalogla) ve JSON yazıcı testleri. */
final class ServisTestleri {
    private ServisTestleri() {}

    /** Testlerin yazdığı dizin: proje içinde (build/), dışarıya yazılmaz. */
    static File temizDizin(String ad) {
        File d = new File("build/coreTest/tmp/" + ad);
        sil(d);
        if (!d.mkdirs()) throw new IllegalStateException("dizin oluşturulamadı: " + d);
        return d;
    }

    static void sil(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File c : l) sil(c);
        if (f.exists() && !f.delete()) throw new IllegalStateException("silinemedi: " + f);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> nesne(String json) throws VeriHatasi {
        return (Map<String, Object>) Json.oku(json);
    }

    static long ms(int y, int ay, int g, int s, int dk) {
        return ZonedDateTime.of(y, ay, g, s, dk, 0, 0, VakitMotoru.TURKIYE).toInstant().toEpochMilli();
    }

    static VakitServisi ac(File dizin) throws IOException {
        return VakitServisi.ac(dizin, MotorTestleri.katalog(), Istisnalar.BOS);
    }

    static void yaz(File f, String s) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
    }

    static void kaydet(TestCalistirici t) {
        t.test("servis: gömülü katalog yüklenir; geliştirme verisi yok, açılışta veri kümesi yok", () -> {
            VakitServisi s = ac(null);
            esit(869, s.katalog().boyut(), "katalog");
            esit(0, s.depo().kumeler().size(), "küme yok");
            esit(869, ((List<?>) Json.oku(s.ilcelerJson())).size(), "ilçe listesi");
            Map<String, Object> o = nesne(s.veriOzetiJson("9206"));
            esit(869L, ((Number) o.get("katalog")).longValue(), "özette katalog");
            esit(null, o.get("ilceSonGun"), "içe aktarılmış veri yok");
        });

        t.test("json yazıcı: kaçışlar ve iç içe yapı", () -> {
            String s = new JsonYazici().nesne().a("a", "x\"y\\z\n ").a("b", 1.5).a("c", 40.0).ad("d").dizi()
                    .d(true).bos().d(-3).diziBitir().nesneBitir().toString();
            esit("{\"a\":\"x\\\"y\\\\z\\n\\u2028\",\"b\":1.5,\"c\":40,\"d\":[true,null,-3]}", s, "çıktı");
            Map<String, Object> m = nesne(s);
            esit("x\"y\\z\n ", m.get("a"), "geri okuma");
        });

        t.test("servis: durum JSON'u (23:30 → yarın İmsak, 00:30 → aktif dünün Yatsı'sı)", () -> {
            VakitServisi s = ac(null);
            Map<String, Object> d = nesne(s.durumJson("9206", ms(2026, 12, 10, 23, 30)));
            esit(Boolean.TRUE, d.get("ok"), "ok");
            esit("2026-12-10", d.get("tarih"), "tarih");
            esit(5L, ((Number) d.get("aktif")).longValue(), "aktif Yatsı");
            esit(0L, ((Number) d.get("siradaki")).longValue(), "sıradaki İmsak");
            esit("2026-12-11", d.get("siradakiGun"), "yarın");
            esit(Boolean.FALSE, d.get("veri"), "motordan");
            dogru(!d.containsKey("gelistirme") && !d.containsKey("takvimGuncellenmeli"), "eski alanlar yok");
            dogru(((Number) d.get("hedef")).longValue() > ms(2026, 12, 10, 23, 30), "hedef ileride");
            @SuppressWarnings("unchecked") Map<String, Object> h = (Map<String, Object>) d.get("hicri");
            esit(Boolean.FALSE, h.get("yaklasik"), "Hicri kesin (resmî doğrulama aralığı)");
            esit(1L, ((Number) h.get("gun")).longValue(), "10 Aralık 2026 = 1 Recep");
            esit(7L, ((Number) h.get("ay")).longValue(), "Recep");

            d = nesne(s.durumJson("9206", ms(2027, 1, 1, 0, 30)));
            esit("2027-01-01", d.get("tarih"), "tarih");
            esit(5L, ((Number) d.get("aktif")).longValue(), "aktif Yatsı");
            esit("2026-12-31", d.get("aktifGun"), "aktif gün dün");
            esit("2027-01-01", d.get("siradakiGun"), "sıradaki bugün");

            d = nesne(s.durumJson("9206", ms(2035, 6, 5, 12, 0)));
            esit(Boolean.TRUE, d.get("ok"), "uzak gelecek de motorla");

            d = nesne(s.durumJson("YOK", ms(2026, 12, 10, 12, 0)));
            esit(Boolean.FALSE, d.get("ok"), "bilinmeyen ilçe");
        });

        t.test("servis: imsakiye aralığı, Ramazan aralığı, arama, en yakın", () -> {
            VakitServisi s = ac(null);
            Map<String, Object> g = nesne(s.gunlerJson("9541", "2027-02-01", "2027-02-28"));
            esit(28, ((List<?>) g.get("gunler")).size(), "Şubat 2027");
            esit(Boolean.FALSE, nesne(s.gunlerJson("9541", "2027-01-01", "2028-12-31")).get("ok"), "çok uzun");
            Map<String, Object> r = nesne(s.ramazanJson(ms(2026, 12, 10, 12, 0)));
            long gun = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse((String) r.get("baslangic")),
                    LocalDate.parse((String) r.get("bitis"))) + 1;
            dogru(gun == 29 || gun == 30, "Ramazan 29 ya da 30 gün: " + gun);
            esit(1448L, ((Number) r.get("hicriYil")).longValue(), "1448");
            // Ramazan içindeyken aynı ayı verir.
            Map<String, Object> r2 = nesne(s.ramazanJson(ms(2027, 2, 20, 12, 0)));
            esit(r.get("baslangic"), r2.get("baslangic"), "içindeyken başlangıç aynı");
            esit("2027-02-08", r.get("baslangic"), "Ramazan 1448 resmî başlangıç");
            esit(Boolean.FALSE, r.get("yaklasik"), "tablo içinde kesin");
            esit(Boolean.FALSE, r.get("buton"), "Ramazan'a 2 ay var: İmsakiye düğmesi yok");
            esit(Boolean.TRUE, r2.get("buton"), "Ramazan içinde düğme var");
            String newYork = IlceListesi.gpsKimlik(40.71, -74.00, "America/New_York", "ABD", "New York");
            long sinir = ms(2027, 2, 1, 1, 0);
            esit(Boolean.TRUE, nesne(s.ramazanJson(sinir)).get("buton"), "İstanbul: 7 gün kala");
            esit(Boolean.FALSE, nesne(s.ramazanJson(sinir, newYork)).get("buton"), "New York: 8 gün kala");

            Ilce gps = s.takipKarari(null, -37.0, -12.0, 30, false).ilce.orElseThrow();
            dogru(gps.id.startsWith("g:"), "şehirlerden uzakta takip GPS koordinatını seçer");
            dogru(!s.takipKarari(gps.id, -37.001, -12.0, 30, false).ilce.isPresent(), "GPS takibi küçük hareketi yok sayar");
            // 2030'da iki Ramazan: 5 Ocak (1451) ve 26 Aralık (1452). Düğme ikisinde de doğru açılıp kapanır.
            Object[][] durum = {
                {ms(2029, 12, 28, 12, 0), "2030-01-05", 1451L, true},  // 8 gün kala: yok
                {ms(2029, 12, 29, 12, 0), "2030-01-05", 1451L, true},  // 7 gün kala: var
                {ms(2030, 1, 5, 0, 30), "2030-01-05", 1451L, true},
                {ms(2030, 2, 3, 23, 0), "2030-01-05", 1451L, true},    // son gün
                {ms(2030, 2, 4, 12, 0), "2030-12-26", 1452L, false},   // bayram: sıradaki Ramazan, düğme yok
                {ms(2030, 6, 1, 12, 0), "2030-12-26", 1452L, false},
                {ms(2030, 12, 19, 12, 0), "2030-12-26", 1452L, true},
                {ms(2031, 1, 20, 12, 0), "2030-12-26", 1452L, true},
            };
            for (int k = 0; k < durum.length; k++) {
                Map<String, Object> x = nesne(s.ramazanJson((Long) durum[k][0]));
                esit(durum[k][1], x.get("baslangic"), "2030 başlangıç #" + k);
                esit(durum[k][2], ((Number) x.get("hicriYil")).longValue(), "2030 hicri yıl #" + k);
                esit(Boolean.FALSE, x.get("yaklasik"), "2030 kesin #" + k);
                esit(k == 0 ? Boolean.FALSE : (Boolean) durum[k][3], x.get("buton"), "2030 düğme #" + k);
            }
            esit("2030-02-03", nesne(s.ramazanJson(ms(2030, 1, 10, 12, 0))).get("bitis"), "1451 bitiş (30 gün)");

            List<?> a = (List<?>) Json.oku(s.araJson("igdir"));
            @SuppressWarnings("unchecked") Map<String, Object> a0 = (Map<String, Object>) a.get(0);
            esit("Iğdır", a0.get("ad"), "ığdır araması ilk sonuç merkez");
            a = (List<?>) Json.oku(s.araJson("SANLIURFA"));
            esit(11, a.size(), "Şanlıurfa'nın katalogdaki 11 çizelgesi (il adıyla arama)");
            a = (List<?>) Json.oku(s.araJson("aladag"));
            @SuppressWarnings("unchecked") Map<String, Object> al = (Map<String, Object>) a.get(0);
            esit("Aladağ", al.get("ad"), "şapkasız arama");
            List<?> hepsi = (List<?>) Json.oku(s.ilcelerJson());
            esit(869, hepsi.size(), "869 ilçe");
            @SuppressWarnings("unchecked") Map<String, Object> ilk = (Map<String, Object>) hepsi.get(0);
            esit("Adana", ilk.get("il"), "tr-TR sıralı ilk il");
            Map<String, Object> y = nesne(s.enYakinJson(39.93, 32.86));
            @SuppressWarnings("unchecked") Map<String, Object> yi = (Map<String, Object>) y.get("ilce");
            esit("9206", yi.get("id"), "Ankara Kızılay yakını → 9206 Ankara");
            y = nesne(s.enYakinJson(40.99, 29.03));
            @SuppressWarnings("unchecked") Map<String, Object> yk = (Map<String, Object>) y.get("ilce");
            esit("9541", yk.get("id"), "Kadıköy → 9541 İstanbul");
        });

        t.test("servis: içe aktarım kalıcıdır, yeniden açılışta yüklenir; bozuk dosya diski değiştirmez", () -> {
            File dz = temizDizin("kalici");
            VakitServisi s = ac(dz);
            String gecerli = IceAktarimTestleri.gecerli();
            Map<String, Object> r = nesne(s.iceAktarJson(gecerli));
            esit(Boolean.TRUE, r.get("ok"), "geçerli içe aktarım: " + r);
            List<String> dosyalar = s.kayitliDosyalar();
            esit(1, dosyalar.size(), "bir dosya: " + dosyalar);

            r = nesne(s.iceAktarJson(gecerli.substring(0, gecerli.length() / 2)));
            esit(Boolean.FALSE, r.get("ok"), "kesik dosya reddedilir");
            dogru(((String) r.get("hata")).length() > 0, "hata mesajı");
            esit(dosyalar, s.kayitliDosyalar(), "disk değişmedi");
            dogru(s.depo().gunluk("T01", LocalDate.of(2028, 2, 29)).isPresent(), "veri duruyor");

            // Yarıda kalmış yazma artığı + yeniden açılış.
            yaz(new File(dz, "veri-000099.json.tmp"), "{yarım");
            VakitServisi s2 = ac(dz);
            dogru(s2.depo().gunluk("T01", LocalDate.of(2028, 2, 29)).isPresent(), "açılışta yüklendi");
            esit(1, s2.depo().kumeler().size(), "içe aktarılan");
            // Katalogda olmayan içe aktarılmış ilçe listede görünür; katalog ilçeleri de durur.
            esit(869 + 4, ((List<?>) Json.oku(s2.ilcelerJson())).size(), "katalog + dosyadaki 4 test ilçesi");
            esit(dosyalar, s2.kayitliDosyalar(), ".tmp temizlendi");
            esit(0, s2.acilisUyarilari().size(), "uyarı yok");
        });

        t.test("servis: bozuk kayıtlı dosya kenara alınır, açılış sürer", () -> {
            File dz = temizDizin("bozuk");
            yaz(new File(dz, "veri-000001.json"), "{\"bicim\":\"ezan-vakit\"");
            VakitServisi s = ac(dz);
            esit(0, s.depo().kumeler().size(), "küme yok");
            esit(1, s.acilisUyarilari().size(), "bir uyarı");
            dogru(s.kayitliDosyalar().contains("veri-000001.json.bozuk"), "kenara alındı: " + s.kayitliDosyalar());
            Map<String, Object> o = nesne(s.veriOzetiJson("9206"));
            esit(1, ((List<?>) o.get("uyarilar")).size(), "özette uyarı");
            esit(Boolean.TRUE, nesne(s.durumJson("9206", ms(2026, 12, 11, 12, 0))).get("ok"), "motor çalışıyor");
        });

        t.test("servis: tamamen örtülen eski kümenin dosyası silinir", () -> {
            File dz = temizDizin("ortulen");
            VakitServisi s = ac(dz);
            String a = SentetikVeri.json(SentetikVeri.ilceler(), LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 10), false);
            String b = SentetikVeri.json(SentetikVeri.ilceler(), LocalDate.of(2028, 1, 1), LocalDate.of(2028, 3, 1), false);
            esit(Boolean.TRUE, nesne(s.iceAktarJson(a)).get("ok"), "a");
            esit(Boolean.TRUE, nesne(s.iceAktarJson(b)).get("ok"), "b");
            esit(1, s.depo().kumeler().size(), "a örtüldü");
            esit(1, s.kayitliDosyalar().size(), "a'nın dosyası silindi: " + s.kayitliDosyalar());
            esit("veri-000002.json", s.kayitliDosyalar().get(0), "kalan b");
        });
    }
}
