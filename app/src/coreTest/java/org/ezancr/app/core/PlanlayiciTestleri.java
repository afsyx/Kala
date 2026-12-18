package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/** Tek "sonraki olay" planlayıcısının saf mantığı. */
final class PlanlayiciTestleri {
    private PlanlayiciTestleri() {}

    static final ZoneId TR = VakitMotoru.TURKIYE;

    /** Her gün aynı vakitler: 06:00 07:30 12:30 15:00 17:30 19:00 (2028-02-10'da Güneş 06:20: dar aralık). */
    static final VakitKaynagi SABIT = (id, t) -> {
        if (!"X".equals(id)) return Optional.empty();
        int[] d = {360, 450, 750, 900, 1050, 1140};
        if (t.equals(LocalDate.of(2028, 2, 10))) d = new int[] {360, 380, 750, 900, 1050, 1140};
        return Optional.of(new GunlukVakitler(id, t, d, null, GunlukVakitler.Kaynak.VERI));
    };

    static Instant an(int y, int ay, int g, int sa, int dk) {
        return LocalDateTime.of(y, ay, g, sa, dk).atZone(TR).toInstant();
    }

    static Planlayici.Plan plan(Instant simdi, Planlayici.Ayarlar a) {
        Optional<Planlayici.Plan> p = Planlayici.sonraki(SABIT, "X", simdi, a);
        dogru(p.isPresent(), "plan bekleniyordu");
        return p.get();
    }

    static void kaydet(TestCalistirici t) {
        t.test("planlayıcı: hiçbir şey açık değilse alarm yok", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            dogru(!Planlayici.sonraki(SABIT, "X", an(2028, 1, 5, 10, 0), a).isPresent(), "boş");
            a.vaktinde[2] = true;
            dogru(!Planlayici.sonraki(SABIT, null, an(2028, 1, 5, 10, 0), a).isPresent(), "ilçe yok → boş");
        });
        t.test("planlayıcı: sonraki olay şu andan kesin büyük; tam vakit anında bir sonrakine geçer", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            a.vaktinde[2] = true; // Öğle
            a.vaktinde[4] = true; // Akşam
            Planlayici.Plan p = plan(an(2028, 1, 5, 10, 0), a);
            esit(an(2028, 1, 5, 12, 30), p.an, "öğle");
            esit(1, p.olaylar.size(), "tek olay");
            esit(Planlayici.Tur.VAKIT_UYARISI, p.olaylar.get(0).tur, "tür");
            esit(Vakit.OGLE, p.olaylar.get(0).vakit, "vakit");
            // Tam 12:30:00'da (alarm anı) öğle tekrar seçilmez → Akşam.
            esit(an(2028, 1, 5, 17, 30), plan(an(2028, 1, 5, 12, 30), a).an, "tam anda sonraki");
            // 1 ms önce hâlâ öğle.
            esit(an(2028, 1, 5, 12, 30), plan(an(2028, 1, 5, 12, 30).minusMillis(1), a).an, "1 ms önce");
            // Akşamdan sonra → yarının öğlesi (gün geçişi).
            esit(an(2028, 1, 6, 12, 30), plan(an(2028, 1, 5, 18, 0), a).an, "yarın");
        });
        t.test("planlayıcı: ön uyarı + vaktinde ayrı alarmlar (15 dk ≥ Doze aralığı), sırası doğru", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            a.vaktinde[3] = true;
            a.once[3] = 15; // İkindi 15:00 → 14:45
            Planlayici.Plan p1 = plan(an(2028, 1, 5, 13, 0), a);
            esit(an(2028, 1, 5, 14, 45), p1.an, "ön uyarı anı");
            esit(Planlayici.Tur.ON_UYARI, p1.olaylar.get(0).tur, "ön uyarı");
            esit(15, p1.olaylar.get(0).dakika, "dk");
            esit(an(2028, 1, 5, 15, 0), p1.olaylar.get(0).vakitAni.toInstant(), "vakit anı");
            Planlayici.Plan p2 = plan(p1.an, a);
            esit(an(2028, 1, 5, 15, 0), p2.an, "vakit anı");
            esit(Planlayici.Tur.VAKIT_UYARISI, p2.olaylar.get(0).tur, "vaktinde");
            dogru(Duration.between(p1.an, p2.an).toMinutes() >= 9, "Doze sınırından uzun aralık");
        });
        t.test("planlayıcı: aynı ana düşen işler tek alarmda birleşir (uyarı + geçiş)", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            a.vaktinde[2] = true;
            a.gecisler = true;
            Planlayici.Plan p = plan(an(2028, 1, 5, 10, 0), a);
            esit(an(2028, 1, 5, 12, 30), p.an, "an");
            esit(2, p.olaylar.size(), "iki olay tek planda");
            dogru(p.uyariIcerir(), "uyarı içerir");
            List<Planlayici.Olay> o = Planlayici.olaylar(SABIT, "X", p.an, a);
            esit(2, o.size(), "olaylar(an) aynı iki olayı verir");
            // 45 dk ön uyarı (Öğle 11:45) + yalnız geçişler: 11:45 tek başına, uyarı içerir.
            a.vaktinde[2] = false;
            a.once[2] = 45;
            Planlayici.Plan p2 = plan(an(2028, 1, 5, 10, 0), a);
            esit(an(2028, 1, 5, 11, 45), p2.an, "ön uyarı geçişten önce");
            esit(1, p2.olaylar.size(), "yalnız ön uyarı");
        });
        t.test("planlayıcı: geçişler + 00:00 (widget/kalıcı bildirim) ve yatsı sonrası yarına geçiş", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            a.gecisler = true;
            Planlayici.Plan p = plan(an(2028, 1, 5, 19, 30), a);
            esit(an(2028, 1, 6, 0, 0), p.an, "gece yarısı");
            esit(Planlayici.Tur.GECE_YARISI, p.olaylar.get(0).tur, "tür");
            esit(LocalDate.of(2028, 1, 6), p.olaylar.get(0).gun, "gün");
            Planlayici.Plan p2 = plan(p.an, a);
            esit(an(2028, 1, 6, 6, 0), p2.an, "imsak");
            esit(Planlayici.Tur.GECIS, p2.olaylar.get(0).tur, "geçiş");
            // Bir gün boyunca zincir: 7 olay (00:00 + 6 vakit), hepsi artan.
            Instant s = an(2028, 1, 7, 0, 0).minusMillis(1);
            int n = 0;
            for (Optional<Planlayici.Plan> q = Planlayici.sonraki(SABIT, "X", s, a);
                 q.isPresent() && q.get().an.isBefore(an(2028, 1, 8, 0, 0));
                 q = Planlayici.sonraki(SABIT, "X", q.get().an, a)) {
                dogru(q.get().an.isAfter(s), "artan");
                s = q.get().an;
                n++;
            }
            esit(7, n, "günde 7 yenileme");
        });
        t.test("planlayıcı: sistem sayacı (saatKala) her vakitten 1 saat önce de yeniler", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            a.saatKala = true; // tek başına da plan üretir (uyarı/geçiş kapalı olsa bile)
            Planlayici.Plan p = plan(an(2028, 1, 5, 10, 0), a);
            esit(an(2028, 1, 5, 11, 30), p.an, "öğleden 1 saat önce");
            esit(Planlayici.Tur.GECIS, p.olaylar.get(0).tur, "geçiş");
            esit(60, p.olaylar.get(0).dakika, "60 dk kala");
            dogru(!p.uyariIcerir(), "uyarı değil");
            // Geçişlerle birlikte: 1 saat kala → vakit → sonraki vaktin 1 saat kalası … gün başına 13 yenileme.
            a.gecisler = true;
            esit(an(2028, 1, 5, 12, 30), plan(an(2028, 1, 5, 11, 30), a).an, "ardından öğlenin kendisi");
            Instant s = an(2028, 1, 7, 0, 0).minusMillis(1);
            int n = 0;
            for (Optional<Planlayici.Plan> q = Planlayici.sonraki(SABIT, "X", s, a);
                 q.isPresent() && q.get().an.isBefore(an(2028, 1, 8, 0, 0));
                 q = Planlayici.sonraki(SABIT, "X", q.get().an, a)) {
                dogru(q.get().an.isAfter(s), "artan");
                s = q.get().an;
                n++;
            }
            esit(13, n, "00:00 + 6 vakit + 6 saat-kala");
            // Kapalıyken (uygulama sayacı / kapalı) 1 saat kala olayı yok.
            a.saatKala = false;
            esit(an(2028, 1, 5, 12, 30), plan(an(2028, 1, 5, 10, 0), a).an, "saatKala kapalı: doğrudan öğle");
        });
        t.test("planlayıcı: ön uyarı önceki vakitle çakışırsa / öncesine düşerse kurulmaz", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            a.once[1] = 30; // Güneş: 2028-02-10'da İmsak 06:00, Güneş 06:20 → 05:50 < İmsak → kurulmaz
            Planlayici.Plan p = plan(an(2028, 2, 10, 0, 30), a);
            esit(an(2028, 2, 11, 7, 0), p.an, "dar günde atlandı, ertesi gün 07:00");
            a.once[1] = 15; // 06:05 > İmsak 06:00 → kurulur
            esit(an(2028, 2, 10, 6, 5), plan(an(2028, 2, 10, 0, 30), a).an, "15 dk kurulur");
            // Tam çakışma: Güneş 06:20 − 20 dk = İmsak → kurulmaz (çekirdek kuralı).
            Planlayici.Ayarlar b = new Planlayici.Ayarlar();
            b.once[1] = 20;
            esit(an(2028, 2, 11, 7, 10), plan(an(2028, 2, 10, 0, 30), b).an, "eşit an = çakışma, kurulmaz");
            // İmsak ön uyarısının önceki vakti dünün Yatsı'sıdır: 45 dk → 05:15 > dün 19:00.
            Planlayici.Ayarlar c = new Planlayici.Ayarlar();
            c.once[0] = 45;
            esit(an(2028, 1, 6, 5, 15), plan(an(2028, 1, 5, 21, 0), c).an, "imsak ön uyarısı yarın 05:15");
        });
        t.test("planlayıcı: geçmiş olaylar yok sayılır (saat ileri alındı / cihaz kapalıydı → fırtına yok)", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            for (int i = 0; i < 6; i++) {
                a.vaktinde[i] = true;
                a.once[i] = 15;
            }
            a.gecisler = true;
            // Saat 3 gün ileri alındı: yalnız şimdiden sonraki tek olay.
            Instant simdi = an(2028, 1, 8, 16, 1);
            Planlayici.Plan p = plan(simdi, a);
            esit(an(2028, 1, 8, 17, 15), p.an, "akşam ön uyarısı");
            dogru(p.an.isAfter(simdi), "gelecekte");
            // Geç tetiklenen alarm: 10 dk'dan eski uyarı gösterilmez.
            Instant t0 = an(2028, 1, 5, 12, 30);
            dogru(Planlayici.uyariGosterilsinMi(t0, t0), "zamanında");
            dogru(Planlayici.uyariGosterilsinMi(t0, t0.plusSeconds(9 * 60)), "Doze gecikmesi (9 dk) gösterilir");
            dogru(!Planlayici.uyariGosterilsinMi(t0, t0.plusSeconds(11 * 60)), "11 dk geç: gösterilmez");
            dogru(!Planlayici.uyariGosterilsinMi(t0, t0.plusSeconds(3 * 3600)), "saatler sonra: gösterilmez");
            dogru(!Planlayici.uyariGosterilsinMi(t0, t0.minusSeconds(3600)), "saat geri alındı: gösterilmez");
        });
        t.test("planlayıcı: ön uyarı süresi 1–240 dk arası serbest; eski 15/30/45 kayıtları aynen", () -> {
            esit(15, Planlayici.Ayarlar.onceOku("15"), "15");
            esit(30, Planlayici.Ayarlar.onceOku("30"), "30");
            esit(45, Planlayici.Ayarlar.onceOku(" 45 "), "45");
            esit(20, Planlayici.Ayarlar.onceOku("20"), "20 artık geçerli");
            esit(1, Planlayici.Ayarlar.onceOku("1"), "alt sınır");
            esit(240, Planlayici.Ayarlar.onceOku("240"), "üst sınır");
            esit(7, Planlayici.Ayarlar.onceOku("7"), "serbest dakika");
            esit(0, Planlayici.Ayarlar.onceOku("0"), "0 kapalı");
            esit(0, Planlayici.Ayarlar.onceOku("241"), "aralık dışı");
            esit(0, Planlayici.Ayarlar.onceOku("-15"), "negatif");
            esit(0, Planlayici.Ayarlar.onceOku("12.5"), "ondalık");
            esit(0, Planlayici.Ayarlar.onceOku("99999999999"), "taşma");
            esit(0, Planlayici.Ayarlar.onceOku(""), "boş");
            esit(0, Planlayici.Ayarlar.onceOku(null), "null");
            esit(0, Planlayici.Ayarlar.onceOku("abc"), "metin");
        });
        t.test("planlayıcı: serbest ön uyarı süreleri (7 dk, 120 dk) doğru ana kurulur; önceki vakte taşan atlanır", () -> {
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            a.once[2] = 7; // Öğle 12:30 → 12:23
            esit(an(2028, 1, 5, 12, 23), plan(an(2028, 1, 5, 10, 0), a).an, "7 dk");
            Planlayici.Plan p = plan(an(2028, 1, 5, 10, 0), a);
            esit(7, p.olaylar.get(0).dakika, "dakika olayda");
            esit(Planlayici.Tur.ON_UYARI, p.olaylar.get(0).tur, "tür");
            Planlayici.Ayarlar b = new Planlayici.Ayarlar();
            b.once[4] = 120; // Akşam 17:30 → 15:30 > İkindi 15:00 → kurulur
            esit(an(2028, 1, 5, 15, 30), plan(an(2028, 1, 5, 10, 0), b).an, "120 dk");
            Planlayici.Ayarlar c = new Planlayici.Ayarlar();
            c.once[4] = 240; // Akşam 17:30 → 13:30 < İkindi 15:00 → çakışma, kurulmaz
            dogru(!Planlayici.sonraki(SABIT, "X", an(2028, 1, 5, 10, 0), c).isPresent()
                    || !Planlayici.sonraki(SABIT, "X", an(2028, 1, 5, 10, 0), c).get().uyariIcerir(),
                    "önceki vakitten önceye düşen 240 dk kurulmaz");
            Planlayici.Ayarlar d = new Planlayici.Ayarlar();
            d.once[0] = 240; // İmsak 06:00 → 02:00 > dün Yatsı 19:00 → kurulur
            esit(an(2028, 1, 6, 2, 0), plan(an(2028, 1, 5, 21, 0), d).an, "imsak 240 dk");
        });
        t.test("planlayıcı: gerçek kaynakta (veri → motor) yıl sonu ve 29 Şubat boyunca kesintisiz zincir", () -> {
            BilesikKaynak k = CizelgeTestleri.kaynak();
            Planlayici.Ayarlar a = new Planlayici.Ayarlar();
            for (int i = 0; i < 6; i++) {
                a.vaktinde[i] = true;
                a.once[i] = 45;
            }
            a.gecisler = true;
            Instant s = an(2027, 12, 30, 12, 0);
            Instant son = an(2028, 4, 3, 0, 0); // 31 Mart'ta veri biter → motor
            int n = 0;
            while (s.isBefore(son)) {
                Optional<Planlayici.Plan> p = Planlayici.sonraki(k, "T01", s, a);
                dogru(p.isPresent(), "plan " + s);
                dogru(p.get().an.isAfter(s), "kesin artan");
                dogru(Duration.between(s, p.get().an).toHours() < 24, "boşluk yok");
                s = p.get().an;
                n++;
            }
            // ~95 gün × (6 vakit + 00:00 + çakışmayan ön uyarılar) — kabaca alt sınır.
            dogru(n > 95 * 7, "olay sayısı " + n);
        });
    }
}
