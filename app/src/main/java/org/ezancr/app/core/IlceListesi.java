package org.ezancr.app.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Yerleşik ilçe kataloğu: 869 temel Türkiye vakit noktası ({@code assets/veri/ilceler.csv}, sütunlar
 * {@code district_id,il,ilce,lat,lon}) ve 130 birleşik idari ilçe ({@code assets/veri/birlesik_ilceler.csv}).
 *
 * <p>Adlar dosyada BÜYÜK harflidir; yüklenirken tr-TR kurallarıyla düzeltilir ({@link #duzgunAd}): "ALADAĞ" → "Aladağ",
 * "IĞDIR" → "Iğdır", "M.EREĞLİSİ" → "M.Ereğlisi". Aynı adlı ilçeleri ayırmak için eklenen parantez içi il harfi
 * ("YENİPAZAR (A)", "ALTINYAYLA(S)") atılır; uygulama zaten "İl / İlçe" gösterir.
 *
 * <p>Büyükşehirlerin merkez ilçeleri (ör. Adalar → 9541, Çankaya → 9206) kendi idari ad ve koordinatlarıyla birleşik
 * ilçe tablosunda tutulur; vakit hesabı üst kaydın koordinatıyla yapılır, görünen ad ve konum eşleşmesi ilçe adına
 * göredir.
 */
public final class IlceListesi implements IlceKatalogu {
    public static final String BASLIK = "district_id,il,ilce,lat,lon";
    private static final Locale TR = new Locale("tr", "TR");

    /** Birleşik ilçe tablosunun başlığı ({@code assets/veri/birlesik_ilceler.csv}). */
    public static final String TAKMA_BASLIK = "ust_id,ilce,lat,lon,ust_gizle";

    private final List<Ilce> ilceler;
    private final List<Ilce> birlesikler;
    private final List<Ilce> dunya;
    private final Set<String> gizliUstler;
    private final Map<String, Ilce> kimlik;

    private IlceListesi(List<Ilce> ilceler, List<Ilce> birlesikler, Set<String> gizliUstler, List<Ilce> dunya) {
        this.ilceler = Collections.unmodifiableList(ilceler);
        this.birlesikler = Collections.unmodifiableList(birlesikler);
        this.dunya = Collections.unmodifiableList(dunya);
        this.gizliUstler = Collections.unmodifiableSet(gizliUstler);
        this.kimlik = new HashMap<>();
        for (Ilce i : ilceler) kimlik.put(i.id, i);
        for (Ilce i : birlesikler) kimlik.put(i.id, i);
        for (Ilce i : dunya) kimlik.put(i.id, i);
    }

    public static final IlceListesi BOS = new IlceListesi(new ArrayList<Ilce>(), new ArrayList<Ilce>(),
            Collections.<String>emptySet(), new ArrayList<Ilce>());

    /** Önceden doğrulanmış/derlenmiş ilçe ve dünya şehir listelerinden doğrudan katalog kurar. */
    public static IlceListesi kur(List<Ilce> ilceler, List<Ilce> birlesikler, Set<String> gizliUstler) {
        return new IlceListesi(ilceler, birlesikler, gizliUstler, new ArrayList<Ilce>());
    }

    public static IlceListesi kur(List<Ilce> ilceler, List<Ilce> birlesikler, Set<String> gizliUstler, List<Ilce> dunya) {
        return new IlceListesi(ilceler, birlesikler, gizliUstler, dunya == null ? new ArrayList<Ilce>() : dunya);
    }

    /** Temel vakit noktaları (869); birleşik ilçeler dahil değil. */
    public List<Ilce> ilceler() {
        return ilceler;
    }

    /**
     * Üst kaydın vakit çizelgesini paylaşan idari ilçeler (ör. Adalar → 9541, Çankaya → 9206). Kimlik
     * {@code <üst>-<arama anahtarı>} ("9541-adalar"); ad ve koordinat ilçenin kendisine, vakit verisi üst kayda aittir.
     */
    public List<Ilce> birlesikler() {
        return birlesikler;
    }

    /** Büyükşehir merkez ilçeleriyle yer değiştirmiş şemsiye üst kayıt mı (ör. 9541 İstanbul, 9206 Ankara). */
    public boolean ustGizli(String id) {
        return id != null && gizliUstler.contains(id);
    }

    /** Kullanıcı listesi ve konum eşleşmesinde kullanılan tüm idari ilçeler ve dünya şehirleri. */
    public List<Ilce> secilebilirIlceler() {
        List<Ilce> l = new ArrayList<>(ilceler.size() + birlesikler.size() + dunya.size());
        for (Ilce i : ilceler) if (!gizliUstler.contains(i.id)) l.add(i);
        l.addAll(birlesikler);
        l.addAll(dunya);
        return l;
    }

    public List<Ilce> dunya() {
        return dunya;
    }

    @Override
    public String veriKimligi(String ilceId) {
        Ilce i = ilceId == null ? null : kimlik.get(ilceId);
        return i == null ? ilceId : i.veriKimligi();
    }

    /**
     * Birleşik ilçe tablosunu ({@link #TAKMA_BASLIK}; {@code #} ile başlayan satır yorum) bu katalogla birleştirir.
     * Üst kaydı olmayan, koordinatı geçersiz, aynı ilde katalog adıyla ya da başka bir birleşik adla çakışan satır
     * hatadır ({@link IllegalArgumentException}).
     */
    public IlceListesi birlesiklerle(String csv) {
        String[] satirlar = csv.replace("\r", "").split("\n");
        if (satirlar.length == 0 || !satirlar[0].replace(String.valueOf((char) 0xFEFF), "").trim().equals(TAKMA_BASLIK)) {
            throw new IllegalArgumentException("Birleşik ilçe tablosu başlığı beklenen biçimde değil");
        }
        Map<String, Boolean> adlar = new HashMap<>();
        for (Ilce i : ilceler) adlar.put(IlceAraci.normallestir(i.il) + "|" + IlceAraci.normallestir(i.ad), Boolean.TRUE);
        List<Ilce> l = new ArrayList<>();
        Set<String> gizli = new HashSet<>();
        for (int n = 1; n < satirlar.length; n++) {
            String s = satirlar[n].trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            String[] a = s.split(",", -1);
            if (a.length != 5) throw new IllegalArgumentException("Birleşik ilçe satırı " + (n + 1) + ": 5 alan gerekir");
            Ilce ust = kimlik.get(a[0].trim());
            String ad = a[1].trim();
            if (ust == null || ust.ust != null) {
                throw new IllegalArgumentException("Birleşik ilçe satırı " + (n + 1) + ": üst kayıt yok");
            }
            double en, bo;
            try {
                en = Double.parseDouble(a[2].trim());
                bo = Double.parseDouble(a[3].trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Birleşik ilçe satırı " + (n + 1) + ": geçersiz koordinat");
            }
            if (en < -90 || en > 90 || bo < -180 || bo > 180) {
                throw new IllegalArgumentException("Birleşik ilçe satırı " + (n + 1) + ": geçersiz koordinat");
            }
            String gizleBayrak = a[4].trim();
            if (!"0".equals(gizleBayrak) && !"1".equals(gizleBayrak)) {
                throw new IllegalArgumentException("Birleşik ilçe satırı " + (n + 1) + ": ust_gizle 0 ya da 1 olmalı");
            }
            String anahtar = IlceAraci.normallestir(ad);
            if (anahtar.isEmpty() || adlar.put(IlceAraci.normallestir(ust.il) + "|" + anahtar, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Birleşik ilçe satırı " + (n + 1) + ": ad boş ya da ilde çakışıyor");
            }
            if ("1".equals(gizleBayrak)) gizli.add(ust.id);
            l.add(new Ilce(ust.id + "-" + anahtar, ust.il, ad, en, bo, ust.rakim, ust.id));
        }
        return new IlceListesi(new ArrayList<>(ilceler), l, gizli, dunya);
    }

    public int boyut() {
        return ilceler.size();
    }

    @Override
    public Optional<Ilce> bul(String ilceId) {
        if (ilceId == null) return Optional.empty();
        Ilce i = kimlik.get(ilceId);
        if (i != null) return Optional.of(i);
        return gpsIlce(ilceId);
    }

    /** Dinamik GPS/koordinat kimliği: {@code g:<lat>,<lon>|<zoneId>|<il>|<ad>}. */
    public static String gpsKimlik(double enlem, double boylam, String bolge, String il, String ad) {
        return String.format(Locale.ROOT, "g:%.3f,%.3f|%s|%s|%s", enlem, boylam,
                bolge == null ? "" : bolge, il == null ? "" : il.replace('|', ' '),
                ad == null ? "" : ad.replace('|', ' '));
    }

    private static Optional<Ilce> gpsIlce(String id) {
        if (!id.startsWith("g:")) return Optional.empty();
        String[] p = id.substring(2).split("\\|", -1);
        if (p.length < 4) return Optional.empty();
        String[] ll = p[0].split(",");
        if (ll.length != 2) return Optional.empty();
        try {
            double en = Double.parseDouble(ll[0]), bo = Double.parseDouble(ll[1]);
            if (!Double.isFinite(en) || !Double.isFinite(bo) || Math.abs(en) > 90 || Math.abs(bo) > 180) {
                return Optional.empty();
            }
            return Optional.of(new Ilce(id, p[2], p[3], en, bo, 0, null, p[1]));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Katalog CSV'sini okur. Bozuksa {@link IllegalArgumentException} (satır numarasıyla). */
    public static IlceListesi oku(String csv) {
        String[] satirlar = csv.replace("\r", "").split("\n");
        if (satirlar.length == 0 || !satirlar[0].replace(String.valueOf((char) 0xFEFF), "").trim().equals(BASLIK)) {
            throw new IllegalArgumentException("İlçe kataloğu başlığı beklenen biçimde değil");
        }
        List<Ilce> l = new ArrayList<>();
        Map<String, Boolean> gorulen = new HashMap<>();
        for (int n = 1; n < satirlar.length; n++) {
            String s = satirlar[n].trim();
            if (s.isEmpty()) continue;
            String[] a = s.split(",", -1);
            if (a.length != 5) throw new IllegalArgumentException("Katalog satırı " + (n + 1) + ": 5 alan gerekir");
            double en, bo;
            try {
                en = Double.parseDouble(a[3]);
                bo = Double.parseDouble(a[4]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Katalog satırı " + (n + 1) + ": geçersiz koordinat");
            }
            String id = a[0].trim();
            if (id.isEmpty() || gorulen.put(id, Boolean.TRUE) != null || en < -90 || en > 90 || bo < -180 || bo > 180) {
                throw new IllegalArgumentException("Katalog satırı " + (n + 1) + ": geçersiz ya da yinelenen kayıt");
            }
            l.add(new Ilce(id, duzgunAd(a[1]), duzgunAd(a[2]), en, bo, 0));
        }
        return new IlceListesi(l, new ArrayList<Ilce>(), Collections.<String>emptySet(), new ArrayList<Ilce>());
    }

    /** Dünya şehirleri CSV'sini (ulke,sehir,lat,lon,bolge) bu katalogla birleştirir. */
    public IlceListesi dunyaIle(String csv) {
        if (csv == null || csv.isEmpty()) return this;
        String[] satirlar = csv.replace("\r", "").split("\n");
        List<Ilce> d = new ArrayList<>();
        for (int n = 1; n < satirlar.length; n++) {
            String s = satirlar[n].trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            String[] a = s.split(",", -1);
            if (a.length != 5) continue;
            try {
                double en = Double.parseDouble(a[2].trim()), bo = Double.parseDouble(a[3].trim());
                String ulke = a[0].trim(), sehir = a[1].trim(), bolge = a[4].trim();
                d.add(new Ilce("d:" + n, ulke, sehir, en, bo, 0, null, bolge));
            } catch (NumberFormatException ignored) {}
        }
        return new IlceListesi(new ArrayList<>(ilceler), new ArrayList<>(birlesikler), new HashSet<>(gizliUstler), d);
    }

    /**
     * BÜYÜK harfli katalog adını tr-TR kurallarıyla düzeltir: her sözcüğün (boşluk, nokta, tire, kesme sonrası) ilk
     * harfi büyük, kalanı küçük. Sondaki ayırt edici il harfi ("(A)") atılır.
     */
    public static String duzgunAd(String ham) {
        String s = ham.trim().replaceAll("\\s*\\(\\p{Lu}\\)$", "");
        String kucuk = s.toLowerCase(TR);
        StringBuilder sb = new StringBuilder(kucuk.length());
        boolean bas = true;
        for (int i = 0; i < kucuk.length(); ) {
            int cp = kucuk.codePointAt(i);
            String c = new String(Character.toChars(cp));
            if (bas && Character.isLetter(cp)) {
                sb.append(c.toUpperCase(TR));
                bas = false;
            } else {
                sb.append(c);
                if (!Character.isLetterOrDigit(cp)) bas = true;
                else if (Character.isDigit(cp)) bas = false;
            }
            i += Character.charCount(cp);
        }
        return sb.toString();
    }
}
