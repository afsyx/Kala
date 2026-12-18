package org.ezancr.app.core;

import java.time.LocalDate;
import java.util.Locale;

/**
 * Hicri tarih. İçe aktarılan veriden ya da doğrulanan aralıkta astronomik motordan ({@link #hesapla})
 * geliyorsa {@code yaklasik == false}; aralık dışında {@code yaklasik == true}.
 */
public final class HicriTarih {
    public static final String[] AY_ADLARI = {
        "Muharrem", "Safer", "Rebîülevvel", "Rebîülâhir", "Cemâziyelevvel", "Cemâziyelâhir",
        "Recep", "Şaban", "Ramazan", "Şevval", "Zilkade", "Zilhicce"
    };

    public final int yil;
    /** 1–12 */
    public final int ay;
    /** 1–30 */
    public final int gun;
    public final boolean yaklasik;

    public HicriTarih(int yil, int ay, int gun, boolean yaklasik) {
        if (ay < 1 || ay > 12 || gun < 1 || gun > 30 || yil < 1) {
            throw new IllegalArgumentException("Geçersiz Hicri tarih: " + yil + "-" + ay + "-" + gun);
        }
        this.yil = yil;
        this.ay = ay;
        this.gun = gun;
        this.yaklasik = yaklasik;
    }

    public String ayAdi() {
        return AY_ADLARI[ay - 1];
    }

    /** Örn. "21 Recep 1448". */
    public String uzun() {
        return gun + " " + ayAdi() + " " + yil;
    }

    /** "1448-07-21" (veri biçimi). */
    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%04d-%02d-%02d", yil, ay, gun) + (yaklasik ? "~" : "");
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof HicriTarih)) return false;
        HicriTarih h = (HicriTarih) o;
        return yil == h.yil && ay == h.ay && gun == h.gun && yaklasik == h.yaklasik;
    }

    @Override
    public int hashCode() {
        return (yil * 13 + ay) * 31 + gun;
    }

    /** "YYYY-AA-GG" → HicriTarih (yaklasik=false); geçersizse null. */
    public static HicriTarih oku(String s) {
        if (s == null || s.length() != 10 || s.charAt(4) != '-' || s.charAt(7) != '-') return null;
        try {
            int y = Integer.parseInt(s.substring(0, 4));
            int m = Integer.parseInt(s.substring(5, 7));
            int d = Integer.parseInt(s.substring(8, 10));
            if (m < 1 || m > 12 || d < 1 || d > 30 || y < 1) return null;
            return new HicriTarih(y, m, d, false);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- Astronomik Hicri takvimi --------------------------------------------------------------------------------
    // Ay başları astronomik motordan gelir (HicriMotoru: 1978/2016 İstanbul rü'yet-i hilâl kriteri; gömülü tablo yok).
    // Doğrulanan dönem (2024-01-12 … 2035-12-31, son ayın 29. gününe kadar) dışında tarih "yaklaşık" işaretlenir.

    /** Doğrulanan dönemin ilk günü: 1 Recep 1445. */
    private static final long KESIN_ILK = LocalDate.of(2024, 1, 12).toEpochDay();
    /** Doğrulanan dönemin son günü (1 Zilkade 1457 ayının 29. günü). */
    private static final long KESIN_SON = LocalDate.of(2035, 12, 31).toEpochDay() + 28;

    /** Doğrulanan dönemin ilk günü. */
    public static LocalDate kesinIlk() {
        return LocalDate.ofEpochDay(KESIN_ILK);
    }

    /** Doğrulanan dönemin son günü. */
    public static LocalDate kesinSon() {
        return LocalDate.ofEpochDay(KESIN_SON);
    }

    /** Miladi tarih → Hicri tarihi (astronomik motor). Doğrulanan dönem dışında {@code yaklasik}. */
    public static HicriTarih hesapla(LocalDate tarih) {
        long g = tarih.toEpochDay();
        int[] h = HicriMotoru.hicri(g);
        return new HicriTarih(h[0], h[1], h[2], g < KESIN_ILK || g > KESIN_SON);
    }
}
