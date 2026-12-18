package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Astronomik Hicri motoru (HicriMotoru, HIJRI.md §2) ve HicriTarih. Karşılaştırma verisi (varsa): referans/. */
final class HicriTestleri {
    private HicriTestleri() {}

    /** coreTest'in yazdığı, hicri_test.js'in okuduğu ay başı dosyası (2000–2060). */
    static final File VEKTOR = new File("build/coreTest/hicri_vektorleri.csv");

    private static long gun(String s) {
        return LocalDate.parse(s).toEpochDay();
    }

    /** HIJRI.md'de "### baslik" ile başlayan bölümün metni (bir sonraki "### " ya da "## " başlığına kadar). */
    private static String bolum(String baslik) throws Exception {
        String md = MotorTestleri.oku(new File(MotorTestleri.REFERANS, "HIJRI.md")).replace("\r", "");
        int a = md.indexOf("### " + baslik);
        dogru(a >= 0, "HIJRI.md bölümü: " + baslik);
        int b = md.indexOf("\n#", a + 4);
        return b < 0 ? md.substring(a) : md.substring(a, b);
    }

    static void kaydet(TestCalistirici t) {
        t.test("hicri motoru: hijri_months.csv'deki 149 resmî ay başının hepsi; ay uzunlukları ve adları", () -> {
            if (MotorTestleri.referansYok(new File(MotorTestleri.REFERANS, "hijri_months.csv"))) return;
            String[] satir = MotorTestleri.oku(new File(MotorTestleri.REFERANS, "hijri_months.csv")).replace("\r", "")
                    .trim().split("\n");
            esit("hijri_year,hijri_month,hijri_name,gregorian_start,length_days", satir[0], "başlık");
            esit(150, satir.length, "149 satır");
            int tutan = 0;
            for (int k = 1; k < satir.length; k++) {
                String[] a = satir[k].split(",", -1);
                int hy = Integer.parseInt(a[0]), hm = Integer.parseInt(a[1]);
                long motor = HicriMotoru.ayBasi(HicriMotoru.ayIndisi(hy, hm));
                esit(a[3], LocalDate.ofEpochDay(motor).toString(), "ay başı " + hy + "-" + hm);
                if (motor == gun(a[3])) tutan++;
                LocalDate g = LocalDate.parse(a[3]);
                esit(new HicriTarih(hy, hm, 1, false), HicriTarih.hesapla(g), "HicriTarih " + g);
                esit(IlceAraci.normallestir(a[2]), IlceAraci.normallestir(HicriTarih.AY_ADLARI[hm - 1]), "ay adı " + g);
                if (!a[4].isEmpty()) esit(Integer.parseInt(a[4]), HicriMotoru.ayUzunlugu(hy, hm), "uzunluk " + g);
                else esit(satir.length - 1, k, "uzunluğu boş yalnız son satır");
                if (k > 1) {
                    HicriTarih dun = HicriTarih.hesapla(g.minusDays(1));
                    esit(Integer.parseInt(satir[k - 1].split(",", -1)[4]), dun.gun, "önceki ayın son günü " + g);
                    dogru(!dun.yaklasik, "kesin " + g);
                }
            }
            System.out.println("    resmî ay başı: " + tutan + "/" + (satir.length - 1));
        });
        t.test("hicri motoru: HIJRI.md §4.1'deki resmî vektörlerin tamamı (2016–2035)", () -> {
            if (MotorTestleri.referansYok(new File(MotorTestleri.REFERANS, "HIJRI.md"))) return;
            Matcher m = Pattern.compile("\\|\\s*(\\d{4}-\\d{2}-\\d{2})\\s*\\|[^|]*\\|\\s*`\\((\\d+),\\s*(\\d+),\\s*(\\d+)\\)`")
                    .matcher(bolum("4.1"));
            int n = 0;
            while (m.find()) {
                n++;
                long g = gun(m.group(1));
                int[] h = HicriMotoru.hicri(g);
                String beklenen = m.group(2) + "-" + m.group(3) + "-" + m.group(4);
                esit(beklenen, h[0] + "-" + h[1] + "-" + h[2], "§4.1 " + m.group(1));
                esit(g, HicriMotoru.miladi(h[0], h[1], h[2]), "geri dönüş " + m.group(1));
            }
            esit(29, n, "§4.1 satır sayısı");
            System.out.println("    §4.1: " + n + "/" + n);
        });
        t.test("hicri motoru: §4.2 tahminleri (2036–2040, resmî değil) — yalnız raporlanır", () -> {
            if (MotorTestleri.referansYok(new File(MotorTestleri.REFERANS, "HIJRI.md"))) return;
            Matcher m = Pattern.compile("\\|\\s*(\\d{4})\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(\\S+)\\s*\\|"
                    + "\\s*(\\d+) d\\s*\\|").matcher(bolum("4.2"));
            int n = 0, tutan = 0;
            StringBuilder fark = new StringBuilder();
            while (m.find()) {
                int hy = Integer.parseInt(m.group(1));
                String[] motor = {
                    LocalDate.ofEpochDay(HicriMotoru.miladi(hy, 1, 1)).toString(),
                    LocalDate.ofEpochDay(HicriMotoru.miladi(hy, 9, 1)).toString(),
                    LocalDate.ofEpochDay(HicriMotoru.miladi(hy, 10, 1)).toString(),
                    LocalDate.ofEpochDay(HicriMotoru.miladi(hy, 12, 10)).toString(),
                    Long.toString(HicriMotoru.miladi(hy + 1, 1, 1) - HicriMotoru.miladi(hy, 1, 1)),
                };
                for (int i = 0; i < 5; i++) {
                    n++;
                    if (motor[i].equals(m.group(i + 2))) tutan++;
                    else fark.append(" ").append(hy).append(":").append(i).append(" ").append(m.group(i + 2))
                            .append("≠").append(motor[i]);
                }
            }
            esit(25, n, "§4.2 değer sayısı");
            System.out.println("    §4.2 (resmî değil): " + tutan + "/" + n + (fark.length() > 0 ? " farklar:" + fark : ""));
        });
        t.test("hicri motoru: 1444 Zilkade (§5 bilinen tek eski fark) raporlanır; motorda düzeltme yok", () -> {
            if (MotorTestleri.referansYok(new File(MotorTestleri.REFERANS, "HIJRI.md"))) return;
            String motor = LocalDate.ofEpochDay(HicriMotoru.miladi(1444, 11, 1)).toString();
            System.out.println("    1 Zilkade 1444: motor " + motor + ", resmî 2023-05-21 (HIJRI.md §5: motor 2023-05-20)");
            esit("2023-05-20", motor, "HIJRI.md §5'teki motor değeri");
        });
        t.test("hicri motoru: 2024-01-12 … 2035-12-31 her gün gidiş-dönüş (4372 gün)", () -> {
            int n = 0;
            for (long g = gun("2024-01-12"); g <= gun("2035-12-31"); g++) {
                int[] h = HicriMotoru.hicri(g);
                esit(g, HicriMotoru.miladi(h[0], h[1], h[2]), "gidiş-dönüş " + LocalDate.ofEpochDay(g));
                n++;
            }
            esit(4372, n, "gün sayısı");
        });
        t.test("hicri motoru: 2000–2060 ay uzunlukları 29/30, yıl uzunlukları 354/355; vektör dosyası yazılır", () -> {
            long ilk = HicriMotoru.ayIndisi(1421, 1), son = HicriMotoru.ayIndisi(1483, 1);
            StringBuilder sb = new StringBuilder("k,ay_basi\n");
            for (long k = ilk; k <= son; k++) {
                long u = HicriMotoru.ayBasi(k + 1) - HicriMotoru.ayBasi(k);
                dogru(u == 29 || u == 30, "ay " + k + " uzunluğu " + u);
                sb.append(k).append(',').append(LocalDate.ofEpochDay(HicriMotoru.ayBasi(k))).append('\n');
            }
            for (int hy = 1421; hy < 1483; hy++) {
                long u = HicriMotoru.miladi(hy + 1, 1, 1) - HicriMotoru.miladi(hy, 1, 1);
                dogru(u == 354 || u == 355, "yıl " + hy + " uzunluğu " + u);
            }
            dogru(HicriMotoru.ayBasi(ilk) <= gun("2000-04-07") && HicriMotoru.ayBasi(son) >= gun("2060-01-01"), "kapsam");
            VEKTOR.getParentFile().mkdirs();
            try (Writer w = new OutputStreamWriter(new FileOutputStream(VEKTOR), StandardCharsets.UTF_8)) {
                w.write(sb.toString());
            }
        });
        t.test("hicri motoru: Amerika batı kıyısı ara değeri ve 54,9° basamağı", () -> {
            esit(-165.4, HicriMotoru.kiyiBoylami(65), "65");
            esit(-163.0, HicriMotoru.kiyiBoylami(55), "55");
            esit(-163.0, HicriMotoru.kiyiBoylami(54.9), "54,9");
            esit(-130.5, HicriMotoru.kiyiBoylami(54.85), "54,85");
            esit(-67.3, HicriMotoru.kiyiBoylami(-55.9), "-55,9");
            yakin(-124.4 + (-121.9 + 124.4) * 0.5, HicriMotoru.kiyiBoylami(38), 1e-9, "38");
            for (int lat = -55; lat <= 65; lat++) dogru(!Double.isNaN(HicriMotoru.kiyiBoylami(lat)), "tanımlı " + lat);
        });
        t.test("hicri motoru: önbelleksiz hesap süresi (149 ay) ölçülür", () -> {
            List<Long> ks = new ArrayList<>();
            for (long k = HicriMotoru.ayIndisi(1445, 7); k <= HicriMotoru.ayIndisi(1457, 11); k++) ks.add(k);
            for (long k : ks) HicriMotoru.hesapla(k); // JIT ısınması
            long t0 = System.nanoTime();
            for (long k : ks) esit(HicriMotoru.ayBasi(k), HicriMotoru.hesapla(k), "önbellek = hesap " + k);
            double ms = (System.nanoTime() - t0) / 1e6;
            System.out.printf("    %d ay %.1f ms (ay başına %.2f ms, JVM)%n", ks.size(), ms, ms / ks.size());
        });
        t.test("hicri: Ramazan 1448 = 8 Şubat 2027; 2030'da iki Ramazan (5 Ocak ve 26 Aralık), hepsi kesin", () -> {
            Object[][] r = {{"2027-02-08", 1448}, {"2030-01-05", 1451}, {"2030-12-26", 1452}, {"2035-11-01", 1457}};
            for (Object[] x : r) {
                LocalDate g = LocalDate.parse((String) x[0]);
                esit(new HicriTarih((Integer) x[1], 9, 1, false), HicriTarih.hesapla(g), "1 Ramazan " + g);
                dogru(HicriTarih.hesapla(g.minusDays(1)).ay == 8, "önceki gün Şaban " + g);
            }
        });
        t.test("hicri: 2000–2060 her gün ardışık; yalnız resmî doğrulama aralığı kesin", () -> {
            HicriTarih onceki = null;
            int kesin = 0;
            for (LocalDate g = LocalDate.of(2000, 6, 1); g.getYear() <= 2060; g = g.plusDays(1)) {
                HicriTarih h = HicriTarih.hesapla(g);
                boolean iceride = !g.isBefore(HicriTarih.kesinIlk()) && !g.isAfter(HicriTarih.kesinSon());
                esit(!iceride, h.yaklasik, "yaklaşık bayrağı " + g);
                if (!h.yaklasik) kesin++;
                if (onceki != null) dogru(VakitVerisi.hicriArdisik(onceki, h), "ardışık " + g + " " + onceki + "→" + h);
                if (onceki != null && h.gun == 1) dogru(onceki.gun == 29 || onceki.gun == 30, "ay uzunluğu " + g);
                onceki = h;
            }
            esit(LocalDate.of(2024, 1, 12), HicriTarih.kesinIlk(), "kesin ilk gün");
            esit(LocalDate.of(2035, 12, 31).plusDays(28), HicriTarih.kesinSon(), "kesin son gün (son resmî ayın 29. günü)");
            esit((int) (HicriTarih.kesinSon().toEpochDay() - HicriTarih.kesinIlk().toEpochDay() + 1), kesin, "kesin gün");
        });
        t.test("hicri: bugün (11 Aralık 2026) = 2 Recep 1448, Ramazan 1447 = 19 Şubat–19 Mart 2026 (29 gün)", () -> {
            esit(new HicriTarih(1448, 7, 2, false), HicriTarih.hesapla(LocalDate.of(2026, 12, 11)), "bugün");
            esit(new HicriTarih(1447, 9, 1, false), HicriTarih.hesapla(LocalDate.of(2026, 2, 19)), "1 Ramazan");
            esit(new HicriTarih(1447, 9, 29, false), HicriTarih.hesapla(LocalDate.of(2026, 3, 19)), "29 Ramazan");
            esit(new HicriTarih(1447, 10, 1, false), HicriTarih.hesapla(LocalDate.of(2026, 3, 20)), "1 Şevval");
            // Aralık dışı: motorun Ramazan 1460 tahmini 2038-09-30 (HIJRI.md §4.2), yaklaşık işaretli.
            esit(new HicriTarih(1460, 9, 1, true), HicriTarih.hesapla(LocalDate.of(2038, 9, 30)), "1 Ramazan 1460");
        });
        t.test("hicri: biçim ve ay adı", () -> {
            HicriTarih h = HicriTarih.oku("1448-09-01");
            esit("1 Ramazan 1448", h.uzun(), "uzun");
            dogru(!h.yaklasik, "veriden");
            dogru(HicriTarih.oku("1448-13-01") == null && HicriTarih.oku("1448-09-31") == null, "geçersiz");
        });
        t.test("hicri: bileşik kaynak — veride varsa veriden, yoksa motordan", () -> {
            VeriDeposu d = new VeriDeposu();
            d.iceAktar(SentetikVeri.json(SentetikVeri.ilceler(), LocalDate.of(2037, 1, 1), LocalDate.of(2037, 1, 10), true));
            BilesikKaynak k = new BilesikKaynak(d, IlceKatalogu.BOS, Istisnalar.BOS);
            HicriTarih veri = k.gunluk("T01", LocalDate.of(2037, 1, 5)).get().hicri;
            dogru(!veri.yaklasik, "veriden (dosyada yazılı → kesin sayılır)");
            HicriTarih motor = HicriTarih.hesapla(LocalDate.of(2037, 1, 5));
            esit(motor.yil * 10000 + motor.ay * 100 + motor.gun, veri.yil * 10000 + veri.ay * 100 + veri.gun, "aynı gün");
            dogru(k.gunluk("T01", LocalDate.of(2037, 1, 11)).get().hicri.yaklasik, "veri dışı, aralık dışı → yaklaşık");
            VeriDeposu d1 = new VeriDeposu();
            d1.iceAktar(SentetikVeri.json(SentetikVeri.ilceler(), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 10), false));
            BilesikKaynak k1 = new BilesikKaynak(d1, IlceKatalogu.BOS, Istisnalar.BOS);
            esit(new HicriTarih(1447, 7, 16, false), k1.gunluk("T01", LocalDate.of(2026, 1, 5)).get().hicri,
                    "dosyada Hicri yok → motordan kesin");
            VeriDeposu d2 = new VeriDeposu();
            d2.iceAktar(SentetikVeri.json(SentetikVeri.ilceler(), LocalDate.of(2037, 1, 1), LocalDate.of(2037, 1, 10), false));
            BilesikKaynak k2 = new BilesikKaynak(d2, IlceKatalogu.BOS, Istisnalar.BOS);
            GunlukVakitler g = k2.gunluk("T01", LocalDate.of(2037, 1, 5)).get();
            dogru(g.kaynak == GunlukVakitler.Kaynak.VERI && g.hicri.yaklasik, "vakit veriden, Hicri aralık dışı → yaklaşık");
        });
    }
}
