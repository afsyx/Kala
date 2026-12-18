package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class IlceTestleri {
    private IlceTestleri() {}

    static Ilce i(String il, String ad, double enlem, double boylam) {
        return new Ilce(il + "/" + ad, il, ad, enlem, boylam, 0);
    }

    static void kaydet(TestCalistirici t) {
        t.test("ilçe: tr-TR il sıralaması (Ç, Ğ, I, İ, Ö, Ş, Ü)", () -> {
            List<String> beklenen = Arrays.asList("Adana", "Afyonkarahisar", "Ağrı", "Bursa", "Çankırı", "Çorum",
                    "Denizli", "Gümüşhane", "Iğdır", "Isparta", "İstanbul", "İzmir", "Kırklareli", "Kırşehir", "Kilis",
                    "Ordu", "Osmaniye", "Siirt", "Sivas", "Şanlıurfa", "Şırnak", "Uşak", "Ünye", "Van");
            List<String> karisik = new ArrayList<>(beklenen);
            Collections.shuffle(karisik, new java.util.Random(7));
            List<String> s = new ArrayList<>(karisik);
            s.sort(IlceAraci.turkceKarsilastirici());
            esit(beklenen, s, "tr-TR sıralama");
            List<String> naif = new ArrayList<>(karisik);
            Collections.sort(naif);
            dogru(!naif.equals(beklenen), "naif (Unicode) sıralama farklı olmalı — test anlamlı");
        });
        t.test("ilçe: il sonra ilçe sırası", () -> {
            List<Ilce> l = IlceAraci.sirala(Arrays.asList(i("İzmir", "Ödemiş", 0, 0), i("İzmir", "Bornova", 0, 0),
                    i("Istanbul", "X", 0, 0), i("Çorum", "Osmancık", 0, 0), i("İzmir", "Ortaca", 0, 0)));
            List<String> ad = new ArrayList<>();
            for (Ilce x : l) ad.add(x.tamAd());
            esit(Arrays.asList("Çorum / Osmancık", "Istanbul / X", "İzmir / Bornova", "İzmir / Ortaca", "İzmir / Ödemiş"),
                    ad, "sıra");
        });
        t.test("ilçe: normalleştirme — Türkçe karakterler", () -> {
            esit(IlceAraci.normallestir("ali imran"), IlceAraci.normallestir("Âl-i İmrân"), "Âl-i İmrân");
            esit("fatiha", IlceAraci.normallestir("Fâtiha"), "Fâtiha");
            esit("yasin", IlceAraci.normallestir("Yâsîn"), "Yâsîn");
            esit("mulk", IlceAraci.normallestir("Mülk"), "Mülk");
        });
        t.test("ilçe: İ/ı/şapka/Türkçe harf duyarsız il-ilçe araması", () -> {
            String[][] ciftler = {
                {"İstanbul", "istanbul"}, {"İstanbul", "ISTANBUL"}, {"Iğdır", "igdir"}, {"Iğdır", "IĞDIR"},
                {"Şanlıurfa", "sanliurfa"}, {"Çankırı", "CANKIRI"}, {"Kahramanmaraş", "kahramanmaras"},
                {"Ağrı", "agri"}, {"Ünye", "unye"}, {"Kâhta", "kahta"}, {"Şehitkâmil", "sehitkamil"},
                {"Eyüpsultan", "eyup sultan"}, {"Afyonkarahisar", "afyon karahisar"}, {"Gümüşhane", "gümüs"},
                {"Ödemiş", "odemis"}, {"Muğla", "mugla"}, {"Elâzığ", "elazig"}, {"Elazığ", "Elâzığ"},
            };
            for (String[] c : ciftler) {
                Ilce x = i("İl", c[0], 0, 0);
                dogru(IlceAraci.eslesir(x, c[1]), c[0] + " ↔ " + c[1]);
            }
            dogru(!IlceAraci.eslesir(i("İl", "Kilis", 0, 0), "kirsehir"), "yanlış eşleşme yok");
            dogru(IlceAraci.eslesir(i("Bursa", "Nilüfer", 0, 0), ""), "boş sorgu");
            dogru(IlceAraci.eslesir(i("Bursa", "Nilüfer", 0, 0), "bursa nil"), "il + ilçe");
        });
        t.test("ilçe: arama sırası — adı sorguyla başlayan, sonra içeren, sonra il eşleşmesi", () -> {
            List<Ilce> l = Arrays.asList(i("Afyonkarahisar", "Merkez", 0, 0), i("İzmir", "Karşıyaka", 0, 0),
                    i("Karabük", "Merkez", 0, 0), i("Ankara", "Kahramankazan", 0, 0), i("Antalya", "Kaş", 0, 0),
                    i("Konya", "Akören", 0, 0));
            List<String> ad = new ArrayList<>();
            for (Ilce x : IlceAraci.ara(l, "kar")) ad.add(x.tamAd());
            // "Ankara" il adı da "kar" içerir → üçüncü grupta.
            esit(Arrays.asList("İzmir / Karşıyaka", "Afyonkarahisar / Merkez", "Ankara / Kahramankazan",
                    "Karabük / Merkez"), ad, "kar");
        });
        t.test("ilçe: Haversine Ankara–İstanbul ≈ 351 km; 1° enlem ≈ 111,2 km; 40°'ta 1° boylam ≈ 0,77×", () -> {
            yakin(351, IlceAraci.haversineKm(39.9334, 32.8597, 41.0082, 28.9784), 4, "Ankara–İstanbul");
            double enlem = IlceAraci.haversineKm(40, 30, 41, 30);
            yakin(111.2, enlem, 0.3, "1° enlem");
            yakin(0.766, IlceAraci.haversineKm(40, 30, 40, 31) / enlem, 0.01, "oran");
            yakin(0, IlceAraci.haversineKm(38.5, 43.4, 38.5, 43.4), 1e-9, "aynı nokta");
        });
        t.test("ilçe: en yakın ilçe Haversine ile (Öklid derece farkı yanlış seçerdi)", () -> {
            Ilce a = i("A", "Doğu", 40.0, 31.2);  // 1,2° boylam ≈ 102 km
            Ilce b = i("B", "Kuzey", 41.0, 30.0); // 1,0° enlem ≈ 111 km
            esit(a, IlceAraci.enYakin(Arrays.asList(b, a), 40.0, 30.0).get(), "en yakın");
            double oklidA = 1.2, oklidB = 1.0;
            dogru(oklidB < oklidA, "Öklid B'yi seçerdi");
            dogru(!IlceAraci.enYakin(Collections.<Ilce>emptyList(), 40, 30).isPresent(), "boş liste");
        });
    }
}
