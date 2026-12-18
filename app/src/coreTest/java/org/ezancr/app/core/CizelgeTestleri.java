package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Optional;

final class CizelgeTestleri {
    private CizelgeTestleri() {}

    static final ZoneId TR = VakitMotoru.TURKIYE;

    static Instant an(int y, int ay, int g, int sa, int dk, int sn) {
        return LocalDateTime.of(y, ay, g, sa, dk, sn).atZone(TR).toInstant();
    }

    /** 2027-12-01 … 2028-03-31 içe aktarılmış (yılbaşı, ay sonları, 29 Şubat), dışı motor. */
    static BilesikKaynak kaynak() throws VeriHatasi {
        VeriDeposu d = new VeriDeposu();
        d.iceAktar(SentetikVeri.json(SentetikVeri.ilceler(), LocalDate.of(2027, 12, 1), LocalDate.of(2028, 3, 31), true));
        return new BilesikKaynak(d, IlceKatalogu.BOS, Istisnalar.BOS);
    }

    static GunCizelgesi.Durum durum(VakitKaynagi k, Instant a) {
        return GunCizelgesi.hesapla(k, "T01", a).get();
    }

    static void kaydet(TestCalistirici t) {
        t.test("çizelge: 23:30 (yatsı sonrası) → aktif bugünün Yatsı'sı, hedef yarının İmsak'ı", () -> {
            BilesikKaynak k = kaynak();
            GunCizelgesi.Durum d = durum(k, an(2028, 1, 15, 23, 30, 0));
            esit(Vakit.YATSI, d.aktif, "aktif");
            esit(LocalDate.of(2028, 1, 15), d.aktifGun, "aktif gün");
            esit(Vakit.IMSAK, d.siradaki, "sıradaki");
            esit(LocalDate.of(2028, 1, 16), d.siradakiGun, "sıradaki gün");
            GunlukVakitler yarin = k.gunluk("T01", LocalDate.of(2028, 1, 16)).get();
            esit(yarin.an(Vakit.IMSAK, TR), d.hedef, "hedef");
            esit(Duration.ofMinutes(30 + yarin.dakika(Vakit.IMSAK)), d.kalan, "kalan");
            esit(GunlukVakitler.Kaynak.VERI, d.bugun.kaynak, "veriden");
        });
        t.test("çizelge: 00:30 (gece yarısı sonrası) → aktif dünün Yatsı'sı, hedef bugünün İmsak'ı", () -> {
            BilesikKaynak k = kaynak();
            GunCizelgesi.Durum d = durum(k, an(2028, 1, 16, 0, 30, 0));
            esit(Vakit.YATSI, d.aktif, "aktif");
            esit(LocalDate.of(2028, 1, 15), d.aktifGun, "aktif gün (dün)");
            esit(k.gunluk("T01", LocalDate.of(2028, 1, 15)).get().an(Vakit.YATSI, TR), d.aktifBaslangic, "başlangıç");
            esit(Vakit.IMSAK, d.siradaki, "sıradaki");
            esit(LocalDate.of(2028, 1, 16), d.siradakiGun, "sıradaki gün (bugün)");
            GunlukVakitler bugun = k.gunluk("T01", LocalDate.of(2028, 1, 16)).get();
            esit(Duration.ofMinutes(bugun.dakika(Vakit.IMSAK) - 30), d.kalan, "kalan");
            dogru(!d.kalan.isNegative() && !d.kalan.isZero(), "pozitif");
        });
        t.test("çizelge: 31 Aralık 23:30 → 1 Ocak İmsak (yıl geçişi)", () -> {
            BilesikKaynak k = kaynak();
            GunCizelgesi.Durum d = durum(k, an(2027, 12, 31, 23, 30, 0));
            esit(Vakit.YATSI, d.aktif, "aktif");
            esit(LocalDate.of(2027, 12, 31), d.aktifGun, "aktif gün");
            esit(LocalDate.of(2028, 1, 1), d.siradakiGun, "sıradaki gün");
            GunlukVakitler ocak = k.gunluk("T01", LocalDate.of(2028, 1, 1)).get();
            esit(Duration.ofMinutes(30 + ocak.dakika(Vakit.IMSAK)), d.kalan, "kalan");
            esit(GunlukVakitler.Kaynak.VERI, ocak.kaynak, "ikisi de veriden");
            // 1 Ocak 00:30: aktif 31 Aralık Yatsı'sı.
            GunCizelgesi.Durum d2 = durum(k, an(2028, 1, 1, 0, 30, 0));
            esit(LocalDate.of(2027, 12, 31), d2.aktifGun, "1 Ocak 00:30 aktif gün");
            esit(Vakit.YATSI, d2.aktif, "aktif");
        });
        t.test("çizelge: 28 Şubat → 29 Şubat → 1 Mart (artık yıl) ve ay sonu 31 Ocak → 1 Şubat", () -> {
            BilesikKaynak k = kaynak();
            esit(LocalDate.of(2028, 2, 29), durum(k, an(2028, 2, 28, 23, 30, 0)).siradakiGun, "28→29 Şubat");
            esit(LocalDate.of(2028, 3, 1), durum(k, an(2028, 2, 29, 23, 30, 0)).siradakiGun, "29 Şubat→1 Mart");
            esit(LocalDate.of(2028, 2, 29), durum(k, an(2028, 3, 1, 0, 30, 0)).aktifGun, "1 Mart 00:30 → 29 Şubat Yatsı");
            esit(LocalDate.of(2028, 2, 1), durum(k, an(2028, 1, 31, 23, 30, 0)).siradakiGun, "31 Ocak→1 Şubat");
            esit(LocalDate.of(2028, 1, 31), durum(k, an(2028, 2, 1, 0, 30, 0)).aktifGun, "1 Şubat 00:30");
        });
        t.test("çizelge: artık olmayan yıl 28 Şubat → 1 Mart (motorla)", () -> {
            BilesikKaynak k = kaynak();
            esit(LocalDate.of(2029, 3, 1), durum(k, an(2029, 2, 28, 23, 30, 0)).siradakiGun, "2029");
        });
        t.test("çizelge: içe aktarılan veri bitince motor devralır (kesintisiz, aynı vakitler)", () -> {
            BilesikKaynak k = kaynak();
            GunCizelgesi.Durum d = durum(k, an(2028, 3, 31, 23, 30, 0)); // yarın (1 Nisan) veri yok
            esit(LocalDate.of(2028, 4, 1), d.siradakiGun, "sıradaki gün");
            GunlukVakitler y = k.gunluk("T01", LocalDate.of(2028, 4, 1)).get();
            esit(GunlukVakitler.Kaynak.MOTOR, y.kaynak, "motor");
            dogru(y.hicri != null, "Hicri var");
            // Veri aynı motordan üretildiği için son gün ile motorun ilk günü tutarlı (değişim ≤ 2 dk).
            GunlukVakitler son = k.gunluk("T01", LocalDate.of(2028, 3, 31)).get();
            esit(GunlukVakitler.Kaynak.VERI, son.kaynak, "son gün veriden");
            for (Vakit v : Vakit.values()) dogru(Math.abs(y.dakika(v) - son.dakika(v)) <= 2, v.ad);
            GunCizelgesi.Durum d3 = durum(k, an(2028, 4, 1, 0, 30, 0)); // dün veri, bugün motor
            esit(LocalDate.of(2028, 3, 31), d3.aktifGun, "aktif dünün Yatsı'sı");
            dogru(durum(k, an(2030, 7, 1, 12, 0, 0)).bugun.kaynak == GunlukVakitler.Kaynak.MOTOR, "uzak gelecek");
        });
        t.test("çizelge: içe aktarılan veri motordan önce gelir (aynı gün, farklı vakit)", () -> {
            LocalDate gun = LocalDate.of(2028, 1, 10);
            GunlukVakitler motor = SentetikVeri.MOTOR.hesapla(SentetikVeri.KADIKOY, gun).get();
            String eski = SentetikVeri.satirlar(SentetikVeri.KADIKOY, gun, gun).get(0);
            String yeniOgle = GunlukVakitler.saatYaz(motor.dakika(Vakit.OGLE) + 2);
            String yeni = eski.replace(" " + motor.saat(Vakit.OGLE) + " ", " " + yeniOgle + " ");
            dogru(!yeni.equals(eski), "satır değişti");
            VeriDeposu d = new VeriDeposu();
            d.iceAktar(SentetikVeri.json(SentetikVeri.ilceler(), LocalDate.of(2028, 1, 1), LocalDate.of(2028, 1, 31), false)
                    .replace("\"" + eski + "\"", "\"" + yeni + "\""));
            BilesikKaynak k = new BilesikKaynak(d, IlceKatalogu.BOS, Istisnalar.BOS);
            GunlukVakitler g = k.gunluk("T01", gun).get();
            esit(GunlukVakitler.Kaynak.VERI, g.kaynak, "veri");
            esit(yeniOgle, g.saat(Vakit.OGLE), "dosyadaki değer (motor + 2 dk)");
        });
        t.test("çizelge: verinin başlangıcından önceki gece (dün verisi yok) motorla hesaplanır", () -> {
            BilesikKaynak k = kaynak();
            GunCizelgesi.Durum d = durum(k, an(2027, 12, 1, 0, 30, 0));
            esit(LocalDate.of(2027, 11, 30), d.aktifGun, "dün");
            esit(GunlukVakitler.Kaynak.MOTOR, k.gunluk("T01", d.aktifGun).get().kaynak, "dün motordan");
        });
        t.test("çizelge: vakit sınırları — tam dakikada vakit girer, 1 sn önce girmemiştir", () -> {
            BilesikKaynak k = kaynak();
            GunlukVakitler g = k.gunluk("T01", LocalDate.of(2028, 2, 10)).get();
            for (Vakit v : Vakit.values()) {
                Instant giris = g.an(v, TR).toInstant();
                GunCizelgesi.Durum tam = durum(k, giris);
                esit(v, tam.aktif, "tam " + v.ad);
                dogru(tam.kalan.getSeconds() >= 60, "tam dakikada kalan > 0: " + tam.kalan);
                GunCizelgesi.Durum once = durum(k, giris.minusSeconds(1));
                esit(v, once.siradaki, "1 sn önce sıradaki " + v.ad);
                esit(Duration.ofSeconds(1), once.kalan, "1 sn önce kalan");
            }
            GunCizelgesi.Durum gy = durum(k, an(2028, 2, 10, 0, 0, 0));
            esit(Vakit.YATSI, gy.aktif, "00:00:00 Yatsı");
            esit(LocalDate.of(2028, 2, 9), gy.aktifGun, "00:00:00 dünün");
            GunCizelgesi.Durum son = durum(k, an(2028, 2, 10, 23, 59, 59));
            esit(LocalDate.of(2028, 2, 11), son.siradakiGun, "23:59:59");
        });
        t.test("çizelge: 4 gün boyunca her 7 sn — kalan > 0, başlangıç ≤ şimdi < hedef, ardışık tutarlılık", () -> {
            BilesikKaynak k = kaynak();
            Instant bas = an(2028, 2, 27, 0, 0, 0), bit = an(2028, 3, 2, 0, 0, 0);
            Vakit oncekiAktif = null;
            int gecis = 0;
            for (Instant a = bas; a.isBefore(bit); a = a.plusSeconds(7)) {
                GunCizelgesi.Durum d = durum(k, a);
                dogru(!d.kalan.isNegative() && !d.kalan.isZero(), "kalan > 0 @" + a);
                dogru(!d.aktifBaslangic.toInstant().isAfter(a), "başlangıç ≤ şimdi @" + a);
                dogru(d.hedef.toInstant().isAfter(a), "hedef > şimdi @" + a);
                esit(Vakit.ile((d.aktif.ordinal() + 1) % 6), d.siradaki, "sıradaki = aktiften sonraki @" + a);
                if (oncekiAktif != null && oncekiAktif != d.aktif) {
                    gecis++;
                    esit(Vakit.ile((oncekiAktif.ordinal() + 1) % 6), d.aktif, "vakitler atlanmadan ilerler @" + a);
                }
                oncekiAktif = d.aktif;
            }
            esit(4 * 6, gecis, "4 günde 24 geçiş");
        });
        t.test("çizelge: bilinmeyen ilçe → boş (çökme yok)", () -> {
            Optional<GunCizelgesi.Durum> d = GunCizelgesi.hesapla(kaynak(), "YOK", an(2028, 1, 1, 12, 0, 0));
            dogru(!d.isPresent(), "boş");
        });
        t.test("çizelge: veri hiç yokken yerleşik katalogla yalnız motordan çalışır", () -> {
            IlceKatalogu katalog = id -> "T02".equals(id) ? Optional.of(SentetikVeri.CANKAYA) : Optional.<Ilce>empty();
            BilesikKaynak k = new BilesikKaynak(new VeriDeposu(), katalog, Istisnalar.BOS);
            GunCizelgesi.Durum d = GunCizelgesi.hesapla(k, "T02", an(2028, 6, 1, 23, 50, 0)).get();
            esit(GunlukVakitler.Kaynak.MOTOR, d.bugun.kaynak, "motor");
            esit(Vakit.IMSAK, d.siradaki, "sıradaki");
            dogru(Collections.singletonList(d).size() == 1, "");
        });
    }
}
