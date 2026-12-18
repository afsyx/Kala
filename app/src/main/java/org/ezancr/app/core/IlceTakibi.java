package org.ezancr.app.core;

import java.util.Collection;
import java.util.Optional;
import java.util.Locale;

/**
 * Konuma göre kullanımda ilçe değişim kararı. Sınırda iki ilçe arasında gidip gelmemek için histerezis:
 * yeni bir konum geldiğinde ilçe yalnız en yakın ilçe şimdiki ilçeden belirgin biçimde daha yakınsa değişir.
 *
 * <p>Kural ({@link #karar}):
 * <ol>
 *   <li>Doğruluğu {@link #EN_KOTU_DOGRULUK_M}'den kötü konum kullanılmaz (ör. kaba hücre konumu).</li>
 *   <li>En yakın seçilebilir ilçe {@link #EN_FAZLA_KM}'den uzaksa (yurt dışı, sahte konum) kullanılmaz.</li>
 *   <li>Şimdiki ilçe yoksa en yakın ilçe seçilir.</li>
 *   <li>En yakın ilçe şimdiki ilçenin kendisiyse değişmez.</li>
 *   <li>Şimdiki ilçe artık aday listesinde değilse (ör. büyükşehir şemsiye kaydı {@code 9541} İstanbul) ve en yakın
 *       ilçe onun alt idari ilçesiyse (ör. {@code 9541-adalar}) ilçe adı hemen güncellenir.</li>
 *   <li>Aksi halde: şimdiki ilçeye uzaklık − en yakın ilçeye uzaklık ≥ eşik ise değişir. Eşik, farklı vakit
 *       çizelgeleri arasında {@link #ESIK_KM}, aynı üst çizelge içindeki komşu büyükşehir ilçeleri arasında
 *       {@link #ESIK_SEHIR_ICI_KM} ile konum doğruluğunun büyüğüdür.</li>
 * </ol>
 * {@code zorla} (kullanıcı özelliği yeni açtığında): histerezis atlanır, en yakın ilçe seçilir.
 */
public final class IlceTakibi {
    private IlceTakibi() {}

    /** Farklı vakit çizelgeleri arasında ilçe değişimi için en az yakınlık farkı (km). */
    public static final double ESIK_KM = 3.0;
    /** Aynı üst çizelgeyi paylaşan komşu büyükşehir ilçeleri arasında en az yakınlık farkı (km). */
    public static final double ESIK_SEHIR_ICI_KM = 1.5;
    /** Bundan kötü doğruluklu konum yok sayılır (metre). */
    public static final double EN_KOTU_DOGRULUK_M = 5000.0;
    /** En yakın ilçe bundan uzaksa konum yok sayılır (km; arayüzdeki tek seferlik bulma ile aynı sınır). */
    public static final double EN_FAZLA_KM = 500.0;

    /** Karar: değişim yoksa {@link #ilce} boş; {@link #neden} kayıt için kısa açıklama. */
    public static final class Karar {
        public final Optional<Ilce> ilce;
        public final String neden;

        Karar(Ilce ilce, String neden) {
            this.ilce = Optional.ofNullable(ilce);
            this.neden = neden;
        }

        @Override
        public String toString() {
            return (ilce.isPresent() ? "değiş → " + ilce.get().id : "değişme") + " (" + neden + ")";
        }
    }

    /**
     * @param mevcut şimdiki ilçe (yoksa null)
     * @param adaylar seçilebilir idari ilçeler (koordinatlı birleşik ilçeler dahil, gizli büyükşehir şemsiyeleri hariç)
     * @param dogrulukM konum doğruluğu (metre); bilinmiyorsa 0 ya da negatif
     * @param zorla kullanıcı özelliği yeni açtı: histerezis yok
     */
    public static Karar karar(Ilce mevcut, Collection<Ilce> adaylar, double enlem, double boylam, double dogrulukM,
            boolean zorla) {
        return karar(mevcut, adaylar, enlem, boylam, dogrulukM, zorla, null);
    }

    static Ilce konumIlcesi(Ilce en, double enlem, double boylam, double km, String bolge) {
        if (km <= 40.0 || bolge == null) return en;
        String ad = String.format(Locale.ROOT, "%.2f°, %.2f°", enlem, boylam);
        String id = IlceListesi.gpsKimlik(enlem, boylam, bolge, en.il, ad);
        return new Ilce(id, en.il, ad, enlem, boylam, 0, null, bolge);
    }

    static Karar karar(Ilce mevcut, Collection<Ilce> adaylar, double enlem, double boylam,
            double dogrulukM, boolean zorla, String bolge) {
        if (Double.isNaN(enlem) || Double.isNaN(boylam) || Math.abs(enlem) > 90 || Math.abs(boylam) > 180) {
            return new Karar(null, "geçersiz konum");
        }
        if (dogrulukM > EN_KOTU_DOGRULUK_M) return new Karar(null, "doğruluk kötü: " + Math.round(dogrulukM) + " m");
        Ilce en = null;
        double enKm = Double.MAX_VALUE;
        boolean mevcutAday = false;
        for (Ilce i : adaylar) {
            if (mevcut != null && i.id.equals(mevcut.id)) mevcutAday = true;
            double m = IlceAraci.haversineKm(enlem, boylam, i.enlem, i.boylam);
            if (m < enKm) {
                enKm = m;
                en = i;
            }
        }
        if (en == null) return new Karar(null, "aday yok");
        if (bolge == null && enKm > EN_FAZLA_KM) return new Karar(null, "çok uzak: " + Math.round(enKm) + " km");
        Ilce secilen = konumIlcesi(en, enlem, boylam, enKm, bolge);
        if (secilen != en) {
            en = secilen;
            enKm = 0;
        }
        if (mevcut == null) return new Karar(en, "ilçe yoktu");
        if (en.id.equals(mevcut.id)) return new Karar(null, "aynı ilçe");
        if (!mevcutAday && mevcut.id.equals(en.ust)) return new Karar(en, "ilçe adı güncellendi");
        if (zorla) return new Karar(en, "zorla");
        double mevcutKm = IlceAraci.haversineKm(enlem, boylam, mevcut.enlem, mevcut.boylam);
        double tabanEsik = mevcut.veriKimligi().equals(en.veriKimligi()) ? ESIK_SEHIR_ICI_KM : ESIK_KM;
        double esik = Math.max(tabanEsik, Math.max(0, dogrulukM) / 1000.0);
        double fark = mevcutKm - enKm;
        if (fark >= esik) return new Karar(en, Math.round(fark * 10) / 10.0 + " km");
        return new Karar(null, "esik");
    }
}
