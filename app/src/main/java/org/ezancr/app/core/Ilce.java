package org.ezancr.app.core;

import java.time.ZoneId;
import java.util.Locale;

/** Bir ilçe/şehir: kimlik, bölge/ülke, ad, koordinatlar (derece, kuzey/doğu pozitif), rakım (metre) ve saat dilimi. */
public final class Ilce {
    public final String id;
    public final String il;
    public final String ad;
    public final double enlem;
    public final double boylam;
    public final double rakim;
    /**
     * Birleşik ilçede (il merkezi vakit çizelgesini paylaşan idari ilçe, ör. Adalar, Çankaya) vaktin hesaplandığı üst
     * kaydın kimliği; normal kayıtta {@code null}.
     */
    public final String ust;
    /** IANA saat dilimi kimliği (ör. "Europe/Istanbul", "Europe/Berlin"). */
    public final String bolge;

    public Ilce(String id, String il, String ad, double enlem, double boylam, double rakim) {
        this(id, il, ad, enlem, boylam, rakim, null, "Europe/Istanbul");
    }

    public Ilce(String id, String il, String ad, double enlem, double boylam, double rakim, String ust) {
        this(id, il, ad, enlem, boylam, rakim, ust, "Europe/Istanbul");
    }

    public Ilce(String id, String il, String ad, double enlem, double boylam, double rakim, String ust, String bolge) {
        this.ust = ust;
        this.id = id;
        this.il = il;
        this.ad = ad;
        this.enlem = enlem;
        this.boylam = boylam;
        this.rakim = rakim;
        this.bolge = (bolge == null || bolge.isEmpty()) ? "Europe/Istanbul" : bolge;
    }

    /** Saat dilimi nesnesi; tanınmayan kimlikte cihazın varsayılan saat dilimine düşer. */
    public ZoneId zoneId() {
        try {
            return ZoneId.of(bolge);
        } catch (RuntimeException e) {
            return ZoneId.systemDefault();
        }
    }

    /** Yerleşik Türkiye ilçesi mi (Türkiye profili için); dünya şehirleri ve GPS koordinatları false. */
    public boolean turkiyeMi() {
        return !id.startsWith("d:") && !id.startsWith("g:");
    }

    /** Vakit verisinin alındığı kimlik: birleşik ilçede üst kayıt, değilse kendisi. */
    public String veriKimligi() {
        return ust == null ? id : ust;
    }

    /** "İl / İlçe" biçiminde görünen ad. */
    public String tamAd() {
        return il + " / " + ad;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%s (%s; %.4f, %.4f)", tamAd(), id, enlem, boylam);
    }
}
