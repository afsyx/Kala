package org.ezancr.app.core;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Locale;

/**
 * Bir ilçenin bir günündeki 6 vakit. Vakitler yerel saatte, gece yarısından itibaren dakika olarak tutulur
 * (dakika hassasiyeti; 0 = 00:00, 1439 = 23:59). Hicri tarih isteğe bağlıdır.
 */
public final class GunlukVakitler {

    /** Vaktin nereden geldiği. */
    public enum Kaynak {
        /** Kullanıcının içe aktardığı takvim verisi (motordan önce gelir). */
        VERI,
        /** Yerleşik vakit motoru ({@link VakitMotoru}). */
        MOTOR
    }

    public final String ilceId;
    public final LocalDate tarih;
    private final int[] dakikalar;
    /** null olabilir. */
    public final HicriTarih hicri;
    public final Kaynak kaynak;

    public GunlukVakitler(String ilceId, LocalDate tarih, int[] dakikalar, HicriTarih hicri, Kaynak kaynak) {
        if (dakikalar.length != 6) throw new IllegalArgumentException("6 vakit gerekir");
        this.ilceId = ilceId;
        this.tarih = tarih;
        this.dakikalar = dakikalar.clone();
        this.hicri = hicri;
        this.kaynak = kaynak;
    }

    /** Vaktin gece yarısından itibaren dakikası. */
    public int dakika(Vakit v) {
        return dakikalar[v.ordinal()];
    }

    public int[] dakikalar() {
        return dakikalar.clone();
    }

    /** Sıfır dolgulu 24 saat "SS:DD". */
    public String saat(Vakit v) {
        return saatYaz(dakika(v));
    }

    /** Vaktin verilen saat dilimindeki anı. */
    public ZonedDateTime an(Vakit v, ZoneId bolge) {
        return LocalDateTime.of(tarih, java.time.LocalTime.MIN).plusMinutes(dakika(v)).atZone(bolge);
    }

    public GunlukVakitler hicriIle(HicriTarih h) {
        return new GunlukVakitler(ilceId, tarih, dakikalar, h, kaynak);
    }

    /** Sıralama değişmezi: 00:00 &lt; İmsak &lt; Güneş &lt; Öğle &lt; İkindi &lt; Akşam &lt; Yatsı &lt; 24:00. */
    public static boolean siraliMi(int[] d) {
        if (d.length != 6 || d[0] <= 0 || d[5] >= 24 * 60) return false;
        for (int i = 1; i < 6; i++) if (d[i] <= d[i - 1]) return false;
        return true;
    }

    public static String saatYaz(int dakika) {
        return String.format(Locale.ROOT, "%02d:%02d", dakika / 60, dakika % 60);
    }

    /** "SS:DD" → dakika; geçersizse -1. Tam olarak 5 karakter, 00–23 saat, 00–59 dakika. */
    public static int saatOku(String s) {
        if (s == null || s.length() != 5 || s.charAt(2) != ':') return -1;
        int h = iki(s, 0), m = iki(s, 3);
        if (h < 0 || m < 0 || h > 23 || m > 59) return -1;
        return h * 60 + m;
    }

    private static int iki(String s, int i) {
        char a = s.charAt(i), b = s.charAt(i + 1);
        if (a < '0' || a > '9' || b < '0' || b > '9') return -1;
        return (a - '0') * 10 + (b - '0');
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(ilceId).append(' ').append(tarih);
        for (Vakit v : Vakit.values()) sb.append(' ').append(saat(v));
        if (hicri != null) sb.append(" [").append(hicri).append(']');
        if (kaynak == Kaynak.MOTOR) sb.append(" (motor)");
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof GunlukVakitler)) return false;
        GunlukVakitler g = (GunlukVakitler) o;
        return ilceId.equals(g.ilceId) && tarih.equals(g.tarih) && Arrays.equals(dakikalar, g.dakikalar)
                && kaynak == g.kaynak && (hicri == null ? g.hicri == null : hicri.equals(g.hicri));
    }

    @Override
    public int hashCode() {
        return ilceId.hashCode() * 31 + tarih.hashCode() * 17 + Arrays.hashCode(dakikalar);
    }
}
