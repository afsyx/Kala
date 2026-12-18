package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Konuma göre kullanım: histerezis kararı ve izin listesi. */
final class KonumTakipTestleri {
    private KonumTakipTestleri() {}

    // ~17 km arayla iki ilçe (aynı enlem); orta çizgi boylam 30,1.
    private static final Ilce A = new Ilce("A", "İl", "A", 40.0, 30.0, 0);
    private static final Ilce B = new Ilce("B", "İl", "B", 40.0, 30.2, 0);
    private static final Ilce C = new Ilce("C", "İl", "C", 40.3, 30.1, 0);
    private static final List<Ilce> ADAY = Arrays.asList(A, B, C);

    private static String sonuc(Ilce mevcut, double enlem, double boylam, double dogruluk) {
        IlceTakibi.Karar k = IlceTakibi.karar(mevcut, ADAY, enlem, boylam, dogruluk, false);
        return k.ilce.isPresent() ? k.ilce.get().id : "-";
    }

    static void kaydet(TestCalistirici t) {
        t.test("konum takibi: sınırda gidip gelme yok (histerezis)", () -> {
            // Orta çizginin iki yanında ±0,01° (~0,85 km) salınım: ilçe hiç değişmez.
            Ilce mevcut = A;
            for (int n = 0; n < 50; n++) {
                double boylam = 30.1 + (n % 2 == 0 ? 0.012 : -0.012);
                IlceTakibi.Karar k = IlceTakibi.karar(mevcut, ADAY, 40.0, boylam, 30, false);
                if (k.ilce.isPresent()) mevcut = k.ilce.get();
            }
            esit("A", mevcut.id, "salınımda A kalır");
            // Eşik: fark ≥ 3 km. Orta çizgiden 1,5 km öte değiştirir, daha az değiştirmez.
            double kmBoylam = IlceAraci.haversineKm(40, 30, 40, 31);
            esit("-", sonuc(A, 40.0, 30.1 + 1.4 / kmBoylam, 20), "1,4 km öte: kalır");
            esit("B", sonuc(A, 40.0, 30.1 + 1.6 / kmBoylam, 20), "1,6 km öte: B");
            // B'ye geçtikten sonra geri dönüş de aynı bant: orta çizginin A yanında 1,4 km → B kalır.
            esit("-", sonuc(B, 40.0, 30.1 - 1.4 / kmBoylam, 20), "geri 1,4 km: B kalır");
            esit("A", sonuc(B, 40.0, 30.1 - 1.6 / kmBoylam, 20), "geri 1,6 km: A");
            // Tam ilçe merkezinde: aynı ilçe.
            esit("-", sonuc(A, 40.0, 30.0, 10), "A merkezinde A");
            esit("C", sonuc(A, 40.3, 30.1, 10), "C merkezinde C");
        });

        t.test("konum takibi: doğruluk, uzaklık, ilk seçim, zorla, birleşik ilçe", () -> {
            double kmBoylam = IlceAraci.haversineKm(40, 30, 40, 31);
            // Kötü doğruluk (> 5 km) yok sayılır; doğruluk eşiği büyütür.
            esit("-", sonuc(A, 40.0, 30.2, 6000), "6 km doğruluk: yok say");
            esit("B", sonuc(A, 40.0, 30.2, 4000), "4 km doğruluk, B merkezinde: B");
            esit("-", sonuc(A, 40.0, 30.1 + 1.8 / kmBoylam, 4000), "fark 3,6 km < doğruluk 4 km: kalır");
            esit("B", sonuc(A, 40.0, 30.1 + 1.8 / kmBoylam, 0), "aynı nokta, doğruluk bilinmiyor: eşik 3 km → B");
            // Yurt dışı / sahte konum (> 500 km) yok sayılır, ilçe yoksa da.
            esit("-", sonuc(A, 52.5, 13.4, 10), "Berlin: yok say");
            esit("-", sonuc(null, 52.5, 13.4, 10), "Berlin, ilçe yok: yok say");
            esit("-", sonuc(A, Double.NaN, 30, 10), "NaN");
            // İlçe yoksa en yakın.
            esit("A", sonuc(null, 40.0, 30.099, 10), "ilçe yok → en yakın");
            // Zorla (özellik yeni açıldı): eşik yok.
            esit("B", IlceTakibi.karar(A, ADAY, 40.0, 30.101, 10, true).ilce.get().id, "zorla");
            dogru(!IlceTakibi.karar(A, ADAY, 40.0, 30.0, 10, true).ilce.isPresent(), "zorla ama aynı ilçe");
            // Birleşik ilçe (kendi koordinatıyla aday olur): gizli üst kayıt A yerine alt ilçe A-x seçilir.
            Ilce birlesikX = new Ilce("A-x", "İl", "X", 40.0, 30.0, 0, "A");
            Ilce birlesikY = new Ilce("A-y", "İl", "Y", 40.0, 30.06, 0, "A"); // ~5,1 km doğuda
            List<Ilce> l = Arrays.asList(birlesikX, birlesikY, B); // A gizli şemsiye olduğu için adaylarda yok
            esit("A-x", IlceTakibi.karar(null, l, 40.0, 30.0, 10, false).ilce.get().id, "birleşik aday olur");
            esit("A-x", IlceTakibi.karar(A, l, 40.0, 30.0, 10, false).ilce.get().id, "eski şemsiye A → A-x yükseltilir");
            dogru(!IlceTakibi.karar(birlesikX, l, 40.0, 30.01, 10, false).ilce.isPresent(), "A-x yanında değişmez");
            esit("A-y", IlceTakibi.karar(birlesikX, l, 40.0, 30.055, 10, false).ilce.get().id, "şehir içi komşu ilçe A-y");
        });

        t.test("konum takibi: gerçek katalog (Adalar, Kadıköy, Çankaya, İzmir, Bartın/Amasra)", () -> {
            IlceListesi k = MotorTestleri.katalog().birlesiklerle(MotorTestleri.oku(MotorTestleri.BIRLESIK));
            VakitServisi s = VakitServisi.ac(null, k, Istisnalar.BOS);
            // Adalar koordinatında İstanbul (9541) değil, Adalar (9541-adalar) seçilmeli.
            esit("9541-adalar", s.takipKarari(null, 40.874, 29.128, 20, false).ilce.get().id, "Adalar merkez");
            esit("9541-kadikoy", s.takipKarari(null, 40.985, 29.040, 20, false).ilce.get().id, "Kadıköy merkez");
            esit("9206-cankaya", s.takipKarari(null, 39.905, 32.860, 20, false).ilce.get().id, "Çankaya merkez");
            esit("9560-konak", s.takipKarari("9206-cankaya", 38.419, 27.129, 20, false).ilce.get().id, "Çankaya → Konak");
            dogru(!s.takipKarari("9560-konak", 38.420, 27.130, 20, false).ilce.isPresent(), "Konak'ta kalır");
            // Önceden şemsiye il kaydı (9541 İstanbul) kayıtlıysa Adalar'da hemen 9541-adalar'a yükseltilir.
            esit("9541-adalar", s.takipKarari("9541", 40.874, 29.128, 20, false).ilce.get().id, "9541 → Adalar");
            // Büyükşehir olmayan ilde hem Merkez (Bartın) hem birleşik ilçe (Amasra) doğru seçilir.
            esit("9285", s.takipKarari(null, 41.630, 32.328, 20, false).ilce.get().id, "Bartın merkez");
            esit("9285-amasra", s.takipKarari("9285", 41.747, 32.386, 20, false).ilce.get().id, "Bartın → Amasra");
            // Bilinmeyen kimlik: ilçe yokmuş gibi.
            esit("9206-cankaya", s.takipKarari("yok", 39.905, 32.860, 20, false).ilce.get().id, "bilinmeyen kimlik");
        });

        t.test("izinler: tam 11 izin (alarm servisi), ACCESS_BACKGROUND_LOCATION var, INTERNET yok", () -> {
            // Yorumlar atılır (yorumda izin adları geçiyor).
            String m = MotorTestleri.oku(new File("src/main/AndroidManifest.xml")).replaceAll("(?s)<!--.*?-->", "");
            Matcher r = Pattern.compile("<uses-permission\\s+android:name=\"([^\"]+)\"").matcher(m);
            java.util.Set<String> izin = new java.util.TreeSet<>();
            while (r.find()) izin.add(r.group(1).replace("android.permission.", ""));
            esit(new java.util.TreeSet<>(Arrays.asList("ACCESS_BACKGROUND_LOCATION", "ACCESS_COARSE_LOCATION",
                    "ACCESS_FINE_LOCATION", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_MEDIA_PLAYBACK", "POST_NOTIFICATIONS",
                    "RECEIVE_BOOT_COMPLETED", "SCHEDULE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT", "VIBRATE", "WAKE_LOCK")),
                    izin, "izin listesi");
            dogru(!m.contains("android.permission.INTERNET"), "INTERNET yok");
            dogru(!m.contains("ACCESS_NETWORK_STATE"), "ACCESS_NETWORK_STATE yok");
            // Tek ön plan servisi: alarm çalarken (en çok 3 dk) ses çalan AlarmServisi; sürekli çalışan servis yok.
            Matcher sv = Pattern.compile("<service\\s+[^>]*android:name=\"([^\"]+)\"").matcher(m);
            java.util.List<String> servisler = new java.util.ArrayList<>();
            while (sv.find()) servisler.add(sv.group(1));
            esit(Arrays.asList(".AlarmServisi"), servisler, "tek servis");
        });
    }
}
