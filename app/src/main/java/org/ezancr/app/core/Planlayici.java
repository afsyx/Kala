package org.ezancr.app.core;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Tek "sonraki olay" planlayıcısının saf mantığı. Android'den bağımsızdır;
 * AlarmManager tarafı yalnız {@link #sonraki} sonucunu tek bir alarm olarak kurar.
 *
 * <p>Olay türleri:
 * <ul>
 *   <li>{@link Tur#VAKIT_UYARISI}: "Vaktinde uyar" açık bir vaktin girdiği an.</li>
 *   <li>{@link Tur#ON_UYARI}: "Vakit öncesi uyar" (1–240 dk) — hedef an önceki vakitten kesin sonra değilse
 *       (çakışma) kurulmaz.</li>
 *   <li>{@link Tur#GECIS}: her vakit geçişi (widget + kalıcı bildirim yenilemesi); yalnız gerekiyorsa.</li>
 *   <li>{@link Tur#GECE_YARISI}: 00:00 (tarih / Hicri / gün listesi yenilemesi); yalnız gerekiyorsa.</li>
 * </ul>
 * Planlayıcı daima <b>şu andan kesin büyük</b> en erken anı seçer; aynı ana düşen bütün olaylar tek planda
 * birleşir. Geçmiş olaylar hiçbir zaman döndürülmez (kapanıp açılma / saat ileri alma sonrası "alarm fırtınası" yok).
 */
public final class Planlayici {
    private Planlayici() {}

    /** Alarm geç tetiklenirse (cihaz kapalıydı, saat ileri alındı) bu süreden eski uyarılar gösterilmez. */
    public static final Duration GEC_KALMA_SINIRI = Duration.ofMinutes(10);
    /** Ön uyarı süresi sınırları (dk): bu aralıkta herhangi bir dakika geçerlidir. */
    public static final int ONCE_EN_AZ = 1, ONCE_EN_COK = 240;

    public enum Tur { VAKIT_UYARISI, ON_UYARI, GECIS, GECE_YARISI }

    /** Planlayıcı girdisi: kullanıcı ayarları. */
    public static final class Ayarlar {
        /** Vakit başına "Vaktinde uyar". */
        public final boolean[] vaktinde = new boolean[6];
        /** Vakit başına ön uyarı süresi (dk); 0 = kapalı. */
        public final int[] once = new int[6];
        /** Vakit geçişleri ve 00:00 da planlansın mı (widget veya kalıcı bildirim varsa). */
        public boolean gecisler;
        /**
         * Her vakitten 1 saat önce de yenileme (widget geri sayımını sistem sayacı yürütüyorsa): Chronometer 1 saatin
         * altında "DD:SS" yazar; widget yeniden kurulunca "0:DD:SS" biçimine geçer (Widgetlar).
         */
        public boolean saatKala;

        /** En az bir vakit uyarısı ya da ön uyarı açık mı. */
        public boolean uyariVar() {
            for (int i = 0; i < 6; i++) if (vaktinde[i] || once[i] > 0) return true;
            return false;
        }

        /** Ön uyarı süresi: 1–240 dk arası tam sayı; aralık dışı / bozuk değer → 0 (kapalı). */
        public static int onceOku(String s) {
            if (s == null) return 0;
            try {
                int d = Integer.parseInt(s.trim());
                if (d >= ONCE_EN_AZ && d <= ONCE_EN_COK) return d;
            } catch (NumberFormatException e) {
                // kapalı
            }
            return 0;
        }
    }

    /** Tek bir olay. */
    public static final class Olay {
        public final Tur tur;
        /** Vakit (GECE_YARISI için null). */
        public final Vakit vakit;
        /** Vaktin ait olduğu takvim günü (GECE_YARISI için başlayan gün). */
        public final LocalDate gun;
        /** Ön uyarı için dakika; diğerleri 0. */
        public final int dakika;
        /** Olayın anı. */
        public final ZonedDateTime an;
        /** Ön uyarı için vaktin kendisi; diğerlerinde {@link #an} ile aynı. */
        public final ZonedDateTime vakitAni;

        Olay(Tur tur, Vakit vakit, LocalDate gun, int dakika, ZonedDateTime an, ZonedDateTime vakitAni) {
            this.tur = tur;
            this.vakit = vakit;
            this.gun = gun;
            this.dakika = dakika;
            this.an = an;
            this.vakitAni = vakitAni;
        }

        @Override
        public String toString() {
            switch (tur) {
                case ON_UYARI: return "ön-uyarı(" + vakit.ad + " " + gun + ", " + dakika + " dk)";
                case VAKIT_UYARISI: return "vakit-uyarısı(" + vakit.ad + " " + gun + ")";
                case GECIS: return "geçiş(" + vakit.ad + " " + gun + ")";
                default: return "gece-yarısı(" + gun + ")";
            }
        }
    }

    /** Planlanacak tek alarm: an + o ana düşen olaylar. */
    public static final class Plan {
        public final Instant an;
        public final List<Olay> olaylar;

        Plan(Instant an, List<Olay> olaylar) {
            this.an = an;
            this.olaylar = Collections.unmodifiableList(olaylar);
        }

        /** Bu plan kullanıcıya görünür bir uyarı içeriyor mu (kesin zaman gerektirir). */
        public boolean uyariIcerir() {
            for (Olay o : olaylar) if (o.tur == Tur.VAKIT_UYARISI || o.tur == Tur.ON_UYARI) return true;
            return false;
        }

        @Override
        public String toString() {
            return an + " " + olaylar;
        }
    }

    public static Optional<Plan> sonraki(VakitKaynagi k, String ilceId, Instant simdi, Ayarlar a) {
        return sonraki(k, ilceId, simdi, a, VakitMotoru.TURKIYE);
    }

    /**
     * Şu andan kesin büyük en erken olay anı ve o ana düşen bütün olaylar. Hiçbir şey açık değilse (ya da ilçe
     * yoksa) boş.
     */
    public static Optional<Plan> sonraki(VakitKaynagi k, String ilceId, Instant simdi, Ayarlar a, ZoneId bolge) {
        if (ilceId == null || (!a.uyariVar() && !a.gecisler && !a.saatKala)) return Optional.empty();
        LocalDate bugun = simdi.atZone(bolge).toLocalDate();
        // Dün (gece yarısı sonrası İmsak'ın önceki vakti), bugün, yarın, öbür gün: yarının İmsak ön uyarısı bugüne
        // düşebilir; Yatsı sonrasında en yakın olay yarındadır.
        List<Olay> aday = adaylar(k, ilceId, bugun.minusDays(1), bugun.plusDays(2), a, bolge);
        Instant en = null;
        for (Olay o : aday) {
            Instant t = o.an.toInstant();
            if (t.isAfter(simdi) && (en == null || t.isBefore(en))) en = t;
        }
        if (en == null) return Optional.empty();
        List<Olay> secilen = new ArrayList<>();
        for (Olay o : aday) if (o.an.toInstant().equals(en)) secilen.add(o);
        return Optional.of(new Plan(en, secilen));
    }

    /** Tam olarak verilen ana düşen olaylar (alarm tetiklendiğinde ne yapılacağını bulmak için). */
    public static List<Olay> olaylar(VakitKaynagi k, String ilceId, Instant an, Ayarlar a) {
        return olaylar(k, ilceId, an, a, VakitMotoru.TURKIYE);
    }

    public static List<Olay> olaylar(VakitKaynagi k, String ilceId, Instant an, Ayarlar a, ZoneId bolge) {
        List<Olay> l = new ArrayList<>();
        if (ilceId == null) return l;
        LocalDate g = an.atZone(bolge).toLocalDate();
        for (Olay o : adaylar(k, ilceId, g.minusDays(1), g.plusDays(1), a, bolge)) {
            if (o.an.toInstant().equals(an)) l.add(o);
        }
        return l;
    }

    /**
     * Alarm {@code planlanan} an için {@code simdi}'de tetiklendi: kullanıcıya uyarı gösterilsin mi? Çok geç kalan
     * (ör. cihaz kapalıyken geçen) uyarılar gösterilmez; yine de widget/bildirim yenilenir.
     */
    public static boolean uyariGosterilsinMi(Instant planlanan, Instant simdi) {
        return !simdi.isBefore(planlanan.minusSeconds(60))
                && Duration.between(planlanan, simdi).compareTo(GEC_KALMA_SINIRI) <= 0;
    }

    /** [ilk, son] günleri arasındaki bütün aday olaylar (geçmiş/gelecek ayrımı yapılmaz). */
    static List<Olay> adaylar(VakitKaynagi k, String ilceId, LocalDate ilk, LocalDate son, Ayarlar a, ZoneId bolge) {
        List<Olay> l = new ArrayList<>();
        Optional<GunlukVakitler> onceki = k.gunluk(ilceId, ilk.minusDays(1));
        for (LocalDate g = ilk; !g.isAfter(son); g = g.plusDays(1)) {
            Optional<GunlukVakitler> og = k.gunluk(ilceId, g);
            if (!og.isPresent()) {
                onceki = og;
                continue;
            }
            GunlukVakitler gv = og.get();
            if (a.gecisler) {
                l.add(new Olay(Tur.GECE_YARISI, null, g, 0, g.atStartOfDay(bolge), g.atStartOfDay(bolge)));
            }
            for (Vakit v : Vakit.values()) {
                ZonedDateTime t = gv.an(v, bolge);
                int i = v.ordinal();
                if (a.once[i] > 0) {
                    ZonedDateTime on = t.minusMinutes(a.once[i]);
                    // Önceki vakit: aynı günün bir önceki vakti; İmsak için önceki günün Yatsı'sı.
                    ZonedDateTime oncekiVakit = v == Vakit.IMSAK
                            ? (onceki.isPresent() ? onceki.get().an(Vakit.YATSI, bolge) : null)
                            : gv.an(Vakit.ile(i - 1), bolge);
                    if (oncekiVakit != null && on.isAfter(oncekiVakit)) {
                        l.add(new Olay(Tur.ON_UYARI, v, g, a.once[i], on, t));
                    }
                }
                if (a.vaktinde[i]) l.add(new Olay(Tur.VAKIT_UYARISI, v, g, 0, t, t));
                if (a.gecisler) l.add(new Olay(Tur.GECIS, v, g, 0, t, t));
                if (a.saatKala) l.add(new Olay(Tur.GECIS, v, g, 60, t.minusHours(1), t));
            }
            onceki = og;
        }
        return l;
    }
}
