package org.ezancr.app.core;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;

/**
 * Üç bölgeli gün zaman çizelgesi. Verilen an için içinde bulunulan vakit, sıradaki vakit,
 * hedef anı ve kalan süre.
 *
 * <ol>
 *   <li>00:00 → bugünün İmsak'ı (hariç): aktif = <b>dünün Yatsı</b>'sı, sıradaki = bugünün İmsak'ı.</li>
 *   <li>İmsak → Yatsı (hariç): aktif = son giren vakit, sıradaki = bugünün bir sonraki vakti.</li>
 *   <li>Yatsı → 23:59:59: aktif = bugünün Yatsı'sı, sıradaki = <b>yarının İmsak</b>'ı (tarih aritmetiği
 *       {@link LocalDate#plusDays} ile: ay/yıl sonu ve 29 Şubat doğal olarak doğru).</li>
 * </ol>
 * Bir vaktin tam dakikasında o vakit girmiş sayılır. Hedef daima şu andan kesin sonradır, kalan süre asla negatif
 * ya da sıfır değildir. Gereken gün için içe aktarılmış veri yoksa kaynak (bileşik) motoru kullanır.
 */
public final class GunCizelgesi {
    private GunCizelgesi() {}

    /** Hesap sonucu. */
    public static final class Durum {
        /** Takvim günü (şu anın yerel tarihi) ve o günün vakitleri — "bugün" satırı. */
        public final GunlukVakitler bugun;
        /** İçinde bulunulan vakit. */
        public final Vakit aktif;
        /** Aktif vaktin ait olduğu gün (00:00–İmsak arasında dün). Vurgulanacak satır. */
        public final LocalDate aktifGun;
        /** Aktif vaktin başladığı an. */
        public final ZonedDateTime aktifBaslangic;
        public final Vakit siradaki;
        /** Sıradaki vaktin ait olduğu gün (yatsı sonrasında yarın). */
        public final LocalDate siradakiGun;
        /** Geri sayım hedefi. */
        public final ZonedDateTime hedef;
        /** Şu andan hedefe kalan süre; daima &gt; 0. */
        public final Duration kalan;

        Durum(GunlukVakitler bugun, Vakit aktif, LocalDate aktifGun, ZonedDateTime aktifBaslangic, Vakit siradaki,
              LocalDate siradakiGun, ZonedDateTime hedef, Duration kalan) {
            this.bugun = bugun;
            this.aktif = aktif;
            this.aktifGun = aktifGun;
            this.aktifBaslangic = aktifBaslangic;
            this.siradaki = siradaki;
            this.siradakiGun = siradakiGun;
            this.hedef = hedef;
            this.kalan = kalan;
        }

        @Override
        public String toString() {
            return "aktif=" + aktif.ad + " (" + aktifGun + ") sıradaki=" + siradaki.ad + " " + hedef.toLocalDateTime()
                    + " kalan=" + kalan;
        }
    }

    public static Optional<Durum> hesapla(VakitKaynagi kaynak, String ilceId, Instant an) {
        return hesapla(kaynak, ilceId, an, VakitMotoru.TURKIYE);
    }

    /** İlçe bilinmiyorsa ya da hiçbir kaynakta gerekli gün yoksa boş. */
    public static Optional<Durum> hesapla(VakitKaynagi kaynak, String ilceId, Instant an, ZoneId bolge) {
        ZonedDateTime simdi = an.atZone(bolge);
        LocalDate bugunTarih = simdi.toLocalDate();
        Optional<GunlukVakitler> bo = kaynak.gunluk(ilceId, bugunTarih);
        if (!bo.isPresent()) return Optional.empty();
        GunlukVakitler bugun = bo.get();

        if (simdi.isBefore(bugun.an(Vakit.IMSAK, bolge))) {
            // Bölge 1: gece yarısı sonrası, İmsak öncesi. Aktif: dünün Yatsı'sı.
            Optional<GunlukVakitler> dun = kaynak.gunluk(ilceId, bugunTarih.minusDays(1));
            if (!dun.isPresent()) return Optional.empty();
            ZonedDateTime hedef = bugun.an(Vakit.IMSAK, bolge);
            return Optional.of(new Durum(bugun, Vakit.YATSI, dun.get().tarih, dun.get().an(Vakit.YATSI, bolge),
                    Vakit.IMSAK, bugunTarih, hedef, Duration.between(simdi, hedef)));
        }

        Vakit aktif = Vakit.IMSAK;
        for (Vakit v : Vakit.values()) if (!simdi.isBefore(bugun.an(v, bolge))) aktif = v;

        if (aktif != Vakit.YATSI) {
            // Bölge 2: gün içi.
            Vakit sonraki = aktif.sonraki();
            ZonedDateTime hedef = bugun.an(sonraki, bolge);
            return Optional.of(new Durum(bugun, aktif, bugunTarih, bugun.an(aktif, bolge), sonraki, bugunTarih,
                    hedef, Duration.between(simdi, hedef)));
        }

        // Bölge 3: Yatsı sonrası → yarının İmsak'ı.
        LocalDate yarinTarih = bugunTarih.plusDays(1);
        Optional<GunlukVakitler> yarin = kaynak.gunluk(ilceId, yarinTarih);
        if (!yarin.isPresent()) return Optional.empty();
        ZonedDateTime hedef = yarin.get().an(Vakit.IMSAK, bolge);
        return Optional.of(new Durum(bugun, Vakit.YATSI, bugunTarih, bugun.an(Vakit.YATSI, bolge), Vakit.IMSAK,
                yarinTarih, hedef, Duration.between(simdi, hedef)));
    }
}
