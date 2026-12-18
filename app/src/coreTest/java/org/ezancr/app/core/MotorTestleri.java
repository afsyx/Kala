package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Vakit motoru testleri: test_vectors.csv'nin her satırı birebir, gömülü katalog, istisnalar ve tüm
 * Türkiye için içe aktarım kapısıyla uyumluluk.
 */
final class MotorTestleri {
    private MotorTestleri() {}

    /** coreTest çalışma dizini app/ (Gradle proje dizini). */
    static final File KATALOG = new File("src/main/assets/veri/ilceler.csv");
    static final File ISTISNA = new File("src/main/assets/veri/istisnalar.csv");
    static final File BIRLESIK = new File("src/main/assets/veri/birlesik_ilceler.csv");
    static final File VEKTORLER = new File("src/coreTest/resources/test_vectors.csv");
    static final File REFERANS = new File("../referans");

    static String oku(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return VakitServisi.utf8(in, 16 * 1024 * 1024);
        }
    }

    private static IlceListesi katalog;

    static synchronized IlceListesi katalog() throws IOException {
        if (katalog == null) katalog = IlceListesi.oku(oku(KATALOG));
        return katalog;
    }

    static final String[] VAKIT = {"imsak", "gunes", "ogle", "ikindi", "aksam", "yatsi"};

    /**
     * Resmî tablolardan türetilen karşılaştırma verisi depoda bulunmayabilir (yayın deposu bu dosyaları taşımaz).
     * Yoksa test atlanır ve bunu yazar; bulunduğunda tam karşılaştırma yapılır.
     */
    static boolean referansYok(File f) {
        if (f.isFile()) return false;
        System.out.println("        (" + f.getName() + " yok; karşılaştırma atlandı)");
        return true;
    }

    static void kaydet(TestCalistirici t) {
        t.test("motor: test_vectors.csv her satır birebir (engine_hhmm, TURKEY_KKTC), engine_seconds farkı", () -> {
            if (referansYok(VEKTORLER)) return;
            IlceListesi k = katalog();
            String[] satirlar = oku(VEKTORLER).replace("\r", "").split("\n");
            esit("district_id,date,prayer,engine_seconds,engine_hhmm", satirlar[0], "başlık");
            int n = 0, uyusan = 0, yilKurali = 0;
            StringBuilder yilKuraliOrnek = new StringBuilder();
            double maks = 0, toplam = 0;
            String maksYer = "";
            StringBuilder uyusmayan = new StringBuilder();
            for (int s = 1; s < satirlar.length; s++) {
                if (satirlar[s].trim().isEmpty()) continue;
                String[] a = satirlar[s].split(",");
                Ilce i = k.bul(a[0]).orElseThrow(() -> new AssertionError("katalogda yok: " + a[0]));
                LocalDate tarih = LocalDate.parse(a[1]);
                int v = -1;
                for (int j = 0; j < 6; j++) if (VAKIT[j].equals(a[2])) v = j;
                dogru(v >= 0, "vakit adı: " + a[2]);
                // Vektörler şartnamenin TURKEY_KKTC profiliyle (±7,00) üretilmiş — 2024 satırları dahil.
                double[] ham = VakitMotoru.ham(i.enlem, i.boylam, VakitMotoru.saatFarki(tarih), tarih,
                        VakitMotoru.Profil.TURKIYE);
                // Uygulamanın yıla bağlı profili (2024: ±7,02) ayrıca sayılır.
                int[] uyg = VakitMotoru.dakikalar(i.enlem, i.boylam, VakitMotoru.saatFarki(tarih), tarih,
                        VakitMotoru.Profil.turkiye(tarih.getYear()));
                double sn = ham[v] * 60.0;
                double fark = Math.abs(sn - Double.parseDouble(a[3]));
                toplam += fark;
                if (fark > maks) {
                    maks = fark;
                    maksYer = satirlar[s];
                }
                String hhmm = GunlukVakitler.saatYaz(VakitMotoru.yuvarla(ham[v]));
                if (!GunlukVakitler.saatYaz(uyg[v]).equals(a[4])) {
                    yilKurali++;
                    dogru(tarih.getYear() <= 2024 && (v == 1 || v == 4), "yıl kuralı farkı yalnız 2024 Güneş/Akşam: "
                            + satirlar[s]);
                    if (yilKuraliOrnek.length() < 400) yilKuraliOrnek.append("\n          ").append(satirlar[s])
                            .append(" → ").append(GunlukVakitler.saatYaz(uyg[v]));
                }
                n++;
                if (hhmm.equals(a[4])) uyusan++;
                else if (uyusmayan.length() < 2000) uyusmayan.append("\n  ").append(satirlar[s]).append(" → ").append(hhmm);
            }
            System.out.printf(Locale.ROOT, "        test vektörü: %d/%d eşleşti; |engine_seconds farkı| maks %.3e sn"
                    + " (%s), ort %.3e sn%n", uyusan, n, maks, maksYer, toplam / n);
            System.out.println("        uygulamanın yıl kuralıyla (2024 ±7,02) vektörden farklı: " + yilKurali
                    + " satır" + yilKuraliOrnek);
            esit(2142, n, "satır sayısı");
            esit(n, uyusan, "eşleşen satır" + uyusmayan);
            dogru(maks < 1e-5, "saniye farkı < 1e-5 (CSV 6 ondalık): " + maks);
        });

        t.test("motor: gün başına tek güneş değerlendirmesi — bilinen fiziksel sınırlar (δ, E)", () -> {
            double[] h = VakitMotoru.gunes(2026, 6, 21);
            yakin(23.44, Math.toDegrees(h[0]), 0.05, "Haziran sapma");
            double[] k = VakitMotoru.gunes(2026, 12, 21);
            yakin(-23.44, Math.toDegrees(k[0]), 0.05, "Aralık sapma");
            yakin(-14.2, VakitMotoru.gunes(2026, 2, 11)[1], 0.4, "11 Şubat ZD");
            yakin(16.4, VakitMotoru.gunes(2026, 11, 3)[1], 0.4, "3 Kasım ZD");
        });

        t.test("motor: Türkiye profili yıla göre (2024 ±7,02; 2025+ ±7,00) ve rakım kullanılmaz", () -> {
            yakin(-7.02, VakitMotoru.Profil.turkiye(2024).temkin(Vakit.GUNES), 1e-12, "2024 Güneş");
            yakin(7.00, VakitMotoru.Profil.turkiye(2025).temkin(Vakit.AKSAM), 1e-12, "2025 Akşam");
            yakin(4.98, VakitMotoru.Profil.turkiye(2030).temkin(Vakit.OGLE), 1e-12, "Öğle");
            yakin(4.02, VakitMotoru.Profil.turkiye(2030).temkin(Vakit.IKINDI), 1e-12, "İkindi");
            esit(3.0, VakitMotoru.saatFarki(LocalDate.of(2026, 7, 1)), "2026 yaz UTC+3");
            esit(3.0, VakitMotoru.saatFarki(LocalDate.of(2026, 1, 1)), "2026 kış UTC+3");
            esit(2.0, VakitMotoru.saatFarki(LocalDate.of(2015, 1, 1)), "2015 kış EET");
        });

        t.test("motor: yuvarlama yarım yukarı ve 1440 ile normalize", () -> {
            esit(5, VakitMotoru.yuvarla(4.5), "4,5 → 5");
            esit(4, VakitMotoru.yuvarla(4.4999), "4,4999 → 4");
            esit(0, VakitMotoru.yuvarla(1439.5), "1439,5 → 00:00");
            esit(1439, VakitMotoru.yuvarla(-0.6), "−0,6 → 23:59");
        });

        t.test("katalog: 869 ilçe, 81 il, tr-TR düzgün adlar, il içinde tekil ad", () -> {
            IlceListesi k = katalog();
            esit(869, k.boyut(), "ilçe sayısı");
            Set<String> iller = new HashSet<>(), ciftler = new HashSet<>();
            for (Ilce i : k.ilceler()) {
                iller.add(i.il);
                dogru(ciftler.add(i.il + "/" + i.ad), "il içinde tekil: " + i);
                dogru(!i.ad.equals(i.ad.toUpperCase(new Locale("tr"))) || i.ad.matches("[0-9 ]+"), "büyük harf kalmış: " + i);
                dogru(i.enlem > 35.8 && i.enlem < 42.2 && i.boylam > 25.8 && i.boylam < 44.9, "Türkiye içinde: " + i);
            }
            esit(81, iller.size(), "il sayısı");
            esit("Adana / Aladağ", k.bul("9147").get().tamAd(), "ALADAĞ");
            esit("Ankara / Ankara", k.bul("9206").get().tamAd(), "ANKARA");
            esit("İstanbul / İstanbul", k.bul("9541").get().tamAd(), "İSTANBUL");
            dogru(iller.contains("Iğdır") && iller.contains("Afyonkarahisar") && iller.contains("Şanlıurfa")
                    && iller.contains("İzmir") && iller.contains("Kırıkkale"), "il adları");
            esit("19 Mayıs", IlceListesi.duzgunAd("19 MAYIS"), "rakamlı");
            esit("M.Ereğlisi", IlceListesi.duzgunAd("M.EREĞLİSİ"), "noktalı");
            esit("Yenipazar", IlceListesi.duzgunAd("YENİPAZAR (A)"), "ayırt edici harf");
            esit("Altınyayla", IlceListesi.duzgunAd("ALTINYAYLA(S)"), "boşluksuz ayırt edici harf");
            esit("Şarki Karaağaç", IlceListesi.duzgunAd("ŞARKİ KARAAĞAÇ"), "iki sözcük");
        });

        t.test("katalog: gömülü dosya teslim edilen districts.csv ile aynı (kimlik, il, ilçe, koordinat)", () -> {
            File d = new File(REFERANS, "districts.csv");
            if (!d.isFile()) {
                System.out.println("        (referans/districts.csv yok; karşılaştırma atlandı)");
                return;
            }
            String[] h = oku(d).replace("\r", "").split("\n");
            String[] g = oku(KATALOG).replace("\r", "").split("\n");
            esit(h.length, g.length, "satır sayısı");
            for (int s = 1; s < h.length; s++) {
                String[] a = h[s].split(",", -1);
                esit(a[0] + "," + a[2] + "," + a[3] + "," + a[4] + "," + a[5], g[s], "satır " + (s + 1));
                esit(a[0], a[1], "district_id");
                esit("0", a[6], "elevation_m 0");
            }
        });

        t.test("birleşik ilçeler: her satırın üst kaydı var, koordinat geçerli, aynı ilde çakışma yok, kimlik tekil", () -> {
            IlceListesi k = katalog().birlesiklerle(oku(BIRLESIK));
            esit(869, k.ilceler().size(), "çizelge sayısı değişmez");
            esit(130, k.birlesikler().size(), "birleşik ilçe sayısı");
            esit(869 - 29 + 130, k.secilebilirIlceler().size(), "seçilebilir ilçe sayısı (29 büyükşehir şemsiyesi gizli)");
            dogru(k.ustGizli("9541") && k.ustGizli("9206") && k.ustGizli("9560"), "büyükşehir şemsiyeleri gizli");
            dogru(!k.ustGizli("9285") && !k.ustGizli("9581"), "büyükşehir olmayan il merkezleri görünür");
            Set<String> kimlik = new HashSet<>();
            Set<String> ilAd = new HashSet<>();
            for (Ilce i : k.ilceler()) ilAd.add(IlceAraci.normallestir(i.il) + "|" + IlceAraci.normallestir(i.ad));
            int kayit = 0;
            for (Ilce b : k.birlesikler()) {
                Ilce ust = katalog().bul(b.ust).orElseThrow(() -> new AssertionError("üst kayıt yok: " + b));
                esit(ust.il, b.il, "il üst kayıttan: " + b.ad);
                dogru(b.enlem > 35.8 && b.enlem < 42.2 && b.boylam > 25.8 && b.boylam < 44.9, "Türkiye içinde: " + b);
                double km = IlceAraci.haversineKm(ust.enlem, ust.boylam, b.enlem, b.boylam);
                dogru(km < 80.0, "üst ile makul uzaklık (<80 km): " + b + " (" + km + " km)");
                esit(ust.id, k.veriKimligi(b.id), "veri kimliği: " + b.ad);
                dogru(kimlik.add(b.id), "tekil kimlik: " + b.id);
                dogru(ilAd.add(IlceAraci.normallestir(b.il) + "|" + IlceAraci.normallestir(b.ad)),
                        "aynı ilde ad çakışması yok: " + b.tamAd());
                dogru(!k.bul(b.id).get().equals(ust), "bul birleşik kaydı döndürür");
                kayit++;
            }
            esit(130, kayit, "sayım");
            // Üst kaydı olmayan, koordinatı bozuk ya da ilde çakışan satır reddedilir.
            IlceListesi kat = katalog();
            dogru(hataVar(() -> kat.birlesiklerle(IlceListesi.TAKMA_BASLIK + "\n1,Çankaya,39.9,32.8,1")), "üst kayıt yok");
            dogru(hataVar(() -> kat.birlesiklerle(IlceListesi.TAKMA_BASLIK + "\n9206,Polatlı,39.6,32.1,1")), "katalog adıyla çakışma");
            dogru(hataVar(() -> kat.birlesiklerle(IlceListesi.TAKMA_BASLIK + "\n9206,Çankaya,39.9,32.8,1\n9206,ÇANKAYA,39.9,32.8,1")),
                    "birleşik adla çakışma");
            dogru(hataVar(() -> kat.birlesiklerle(IlceListesi.TAKMA_BASLIK + "\n9206,Çankaya,99.0,32.8,1")), "bozuk koordinat");
            dogru(hataVar(() -> kat.birlesiklerle(IlceListesi.TAKMA_BASLIK + "\n9206,Çankaya,39.9,32.8,2")), "bozuk ust_gizle");
            dogru(hataVar(() -> kat.birlesiklerle("a,b\n")), "bozuk başlık");
        });

        t.test("birleşik ilçeler: \"çankaya\"/\"adalar\"/\"kadikoy\" bulunur, konum gerçek ilçeyi seçer, vakit üst kayıttan", () -> {
            IlceListesi k = katalog().birlesiklerle(oku(BIRLESIK));
            Istisnalar ist = Istisnalar.oku(Istisnalar.BASLIK + "\n9206,2026-03-01,ogle,13:00,13:01\n");
            VakitServisi s = VakitServisi.ac(null, k, ist);
            for (String q : new String[] {"çankaya", "CANKAYA", "Çankaya", "cankaya"}) {
                String j = s.araJson(q);
                dogru(j.startsWith("[{\"id\":\"9206-cankaya\",\"il\":\"Ankara\",\"ad\":\"Çankaya\""), q + " → " + j);
                dogru(j.contains("\"ust\":\"9206\""), "üst kayıt JSON'da: " + q);
            }
            dogru(s.araJson("kadikoy").startsWith("[{\"id\":\"9541-kadikoy\",\"il\":\"İstanbul\",\"ad\":\"Kadıköy\""),
                    "kadikoy → " + s.araJson("kadikoy"));
            dogru(s.araJson("adalar").startsWith("[{\"id\":\"9541-adalar\",\"il\":\"İstanbul\",\"ad\":\"Adalar\""),
                    "adalar → " + s.araJson("adalar"));
            dogru(s.araJson("üsküdar").contains("\"9541-uskudar\""), "üsküdar");
            dogru(s.ilcelerJson().contains("\"9206-cankaya\""), "tam listede de var");
            dogru(!s.ilcelerJson().contains("\"id\":\"9541\","), "büyükşehir şemsiyesi 9541 listede gizli");
            dogru(!s.ilcelerJson().contains("\"id\":\"9206\","), "büyükşehir şemsiyesi 9206 listede gizli");
            dogru(s.ilcelerJson().contains("\"id\":\"9285\","), "büyükşehir olmayan Bartın listede görünür");
            LocalDate[] gunler = {LocalDate.of(2026, 3, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2028, 2, 29)};
            for (LocalDate g : gunler) {
                esit(s.kaynak().gunluk("9206", g).get(), s.kaynak().gunluk("9206-cankaya", g).get(), "Çankaya = Ankara " + g);
                esit(s.kaynak().gunluk("9541", g).get(), s.kaynak().gunluk("9541-adalar", g).get(), "Adalar = İstanbul " + g);
                esit(s.kaynak().gunluk("9541", g).get(), s.kaynak().gunluk("9541-kadikoy", g).get(), "Kadıköy = İstanbul " + g);
            }
            esit("13:00", s.kaynak().gunluk("9206-cankaya", LocalDate.of(2026, 3, 1)).get().saat(Vakit.OGLE),
                    "istisna üst kayıttan");
            long ms = java.time.ZonedDateTime.of(2026, 12, 11, 12, 0, 0, 0, java.time.ZoneId.of("Europe/Istanbul"))
                    .toInstant().toEpochMilli();
            String d = s.durumJson("9541-adalar", ms);
            dogru(d.contains("\"ad\":\"Adalar\""), "durum adı Adalar: " + d);
            String a = s.durumJson("9541", ms);
            esit(a.substring(a.indexOf("\"tarih\"")), d.substring(d.indexOf("\"tarih\"")), "Adalar ve İstanbul vakit gövdesi aynı");
            // Konumdan bul: Adalar, Kadıköy, Çankaya ve negatif örnek (Bartın Merkez vs Amasra).
            dogru(s.enYakinJson(40.874, 29.128).contains("\"id\":\"9541-adalar\""), "Adalar konumu → Adalar");
            dogru(s.enYakinJson(40.985, 29.040).contains("\"id\":\"9541-kadikoy\""), "Kadıköy konumu → Kadıköy");
            dogru(s.enYakinJson(39.905, 32.860).contains("\"id\":\"9206-cankaya\""), "Çankaya konumu → Çankaya");
            dogru(s.enYakinJson(41.630, 32.328).contains("\"id\":\"9285\""), "Bartın Merkez → Bartın");
            dogru(s.enYakinJson(41.747, 32.386).contains("\"id\":\"9285-amasra\""), "Amasra → Amasra");
        });

        t.test("istisnalar: gömülü tablo yalnız başlık (0 satır); satırlı tablo motorun üstüne uygulanır", () -> {
            esit(0, Istisnalar.oku(oku(ISTISNA)).boyut(), "gömülü tablo boş");
            Istisnalar ist = Istisnalar.oku(Istisnalar.BASLIK + "\r\n9206,2026-03-01,ogle,13:00,13:01\r\n");
            esit(1, ist.boyut(), "bir satır");
            VakitMotoru m = new VakitMotoru(katalog(), ist);
            esit("13:00", m.gunluk("9206", LocalDate.of(2026, 3, 1)).get().saat(Vakit.OGLE), "düzeltilmiş");
            VakitMotoru m0 = new VakitMotoru(katalog(), Istisnalar.BOS);
            esit(m0.gunluk("9206", LocalDate.of(2026, 3, 2)).get(), m.gunluk("9206", LocalDate.of(2026, 3, 2)).get(),
                    "diğer gün aynı");
            dogru(hataVar(() -> Istisnalar.oku("a,b\n")), "bozuk başlık");
            dogru(hataVar(() -> Istisnalar.oku(Istisnalar.BASLIK + "\n9206,2026-13-01,ogle,13:00,13:01")), "bozuk tarih");
            dogru(hataVar(() -> Istisnalar.oku(Istisnalar.BASLIK + "\n9206,2026-03-01,ogl,13:00,13:01")), "bozuk vakit");
        });

        t.test("içe aktarım: tüm Türkiye yıllık dosyası (869 ilçe × 366 gün, 2028) doğrulanır, motorla aynı", () -> {
            long t0 = System.nanoTime();
            String j = tumTurkiyeJson(2028);
            File f = new File("build/coreTest/tmp/tum-turkiye-2028.json");
            if (f.getParentFile().isDirectory() || f.getParentFile().mkdirs()) {
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                    o.write(j.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            long t1 = System.nanoTime();
            VakitServisi s = VakitServisi.ac(null, katalog(), Istisnalar.BOS);
            java.util.Map<String, Object> r = ServisTestleri.nesne(s.iceAktarJson(j));
            long t2 = System.nanoTime();
            esit(Boolean.TRUE, r.get("ok"), "içe aktarım: " + r);
            esit(869L, ((Number) r.get("ilceSayisi")).longValue(), "ilçe");
            System.out.printf(Locale.ROOT, "        dosya %.1f MB, üretim %d ms, doğrulama+içe aktarım %d ms%n",
                    j.getBytes(java.nio.charset.StandardCharsets.UTF_8).length / 1e6, (t1 - t0) / 1_000_000,
                    (t2 - t1) / 1_000_000);
            VakitMotoru m = new VakitMotoru(katalog(), Istisnalar.BOS);
            for (String id : new String[] {"9206", "9541", "9930", "9419"}) {
                GunlukVakitler v = s.kaynak().gunluk(id, LocalDate.of(2028, 2, 29)).get();
                esit(GunlukVakitler.Kaynak.VERI, v.kaynak, "veriden " + id);
                esit(java.util.Arrays.toString(m.gunluk(id, LocalDate.of(2028, 2, 29)).get().dakikalar()),
                        java.util.Arrays.toString(v.dakikalar()), "aynı vakitler " + id);
            }
        });

        t.test("motor: 869 ilçe × 2026–2028 — sıralı, ardışık günde ≤ 5 dk değişim (içe aktarım kapısıyla uyumlu)", () -> {
            VakitMotoru m = new VakitMotoru(katalog(), Istisnalar.BOS);
            int maks = 0;
            String yer = "";
            for (Ilce i : katalog().ilceler()) {
                int[] onceki = null;
                for (LocalDate g = LocalDate.of(2026, 1, 1); g.getYear() <= 2028; g = g.plusDays(1)) {
                    GunlukVakitler v = m.gunluk(i.id, g).orElseThrow(() -> new AssertionError("hesaplanamadı " + i));
                    int[] d = v.dakikalar();
                    if (onceki != null) {
                        for (int k = 0; k < 6; k++) {
                            int f = Math.abs(d[k] - onceki[k]);
                            if (f > maks) {
                                maks = f;
                                yer = i + " " + g + " " + VAKIT[k];
                            }
                        }
                    }
                    onceki = d;
                }
            }
            System.out.println("        en büyük ardışık gün değişimi: " + maks + " dk (" + yer + ")");
            dogru(maks <= VakitVerisi.GUNLUK_DEGISIM_SINIRI, "≤ sınır");
        });

        t.test("motor: küresel şehirler, DST geçişi ve yüksek enlem 1/7 gece koruması", () -> {
            String dunyaCsv = new String(java.nio.file.Files.readAllBytes(
                    new File("../app/src/main/assets/veri/dunya.csv").toPath()), java.nio.charset.StandardCharsets.UTF_8);
            IlceListesi kat = katalog().dunyaIle(dunyaCsv);
            dogru(kat.dunya().size() >= 100, "en az 100 dünya şehri: " + kat.dunya().size());
            VakitMotoru m = new VakitMotoru(kat, Istisnalar.BOS);
            for (Ilce sehir : kat.dunya()) {
                for (LocalDate g : new LocalDate[] {
                        LocalDate.of(2026, 3, 29), LocalDate.of(2026, 6, 21),
                        LocalDate.of(2026, 10, 25), LocalDate.of(2026, 12, 21)}) {
                    GunlukVakitler v = m.gunluk(sehir.id, g)
                            .orElseThrow(() -> new AssertionError("hesaplanamadı: " + sehir + " " + g));
                    dogru(GunlukVakitler.siraliMi(v.dakikalar()), "sıralı " + sehir + " " + g);
                }
            }
            // Berlin yaz saati geçişi (28 Mart UTC+1 -> 29 Mart UTC+2): Öğle yaklaşık +60 dk sıçramalı
            Ilce berlin = kat.dunya().stream().filter(i -> "Berlin".equals(i.ad)).findFirst().get();
            int ogleKis = m.gunluk(berlin.id, LocalDate.of(2026, 3, 28)).get().dakika(Vakit.OGLE);
            int ogleYaz = m.gunluk(berlin.id, LocalDate.of(2026, 3, 29)).get().dakika(Vakit.OGLE);
            dogru(ogleYaz - ogleKis >= 55 && ogleYaz - ogleKis <= 65, "DST +60 dk: " + ogleKis + "->" + ogleYaz);

            // Dinamik GPS koordinat kimliği (Türkiye dışı)
            String gid = IlceListesi.gpsKimlik(52.52, 13.405, "Europe/Berlin", "Almanya", "Berlin");
            Ilce gi = kat.bul(gid).orElseThrow(() -> new AssertionError("GPS ilçe çözülemedi"));
            esit(false, gi.turkiyeMi(), "GPS global profil");
            dogru(m.gunluk(gid, LocalDate.of(2026, 6, 21)).isPresent(), "GPS vakit hesabı");
        });
    }

    /** Tüm Türkiye yıllık dosyası (içe aktarım testi için motorla üretilir). */
    static String tumTurkiyeJson(int yil) throws IOException {
        return SentetikVeri.json(katalog().ilceler(), LocalDate.of(yil, 1, 1), LocalDate.of(yil, 12, 31), true)
                .replace("SENTETİK test verisi", yil + " tüm Türkiye (motorla üretildi)");
    }

    static boolean hataVar(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }
}
