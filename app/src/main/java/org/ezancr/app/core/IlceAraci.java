package org.ezancr.app.core;

import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** İl/ilçe sıralama, arama ve en yakın ilçe. */
public final class IlceAraci {
    private IlceAraci() {}

    public static final Locale TR = new Locale("tr", "TR");
    /** Ortalama Dünya yarıçapı (km). */
    public static final double DUNYA_YARICAPI_KM = 6371.0088;

    /** Türkçe alfabetik karşılaştırıcı (Ç, Ğ, I, İ, Ö, Ş, Ü doğru yerde). Collator iş parçacığı güvenli değil. */
    public static Comparator<String> turkceKarsilastirici() {
        final Collator c = Collator.getInstance(TR);
        c.setStrength(Collator.SECONDARY);
        return (a, b) -> {
            synchronized (c) {
                return c.compare(a, b);
            }
        };
    }

    /** Önce il, sonra ilçe adına göre Türkçe sıralı yeni liste. */
    public static List<Ilce> sirala(Collection<Ilce> ilceler) {
        Comparator<String> k = turkceKarsilastirici();
        List<Ilce> l = new ArrayList<>(ilceler);
        l.sort((a, b) -> {
            int r = k.compare(a.il, b.il);
            return r != 0 ? r : k.compare(a.ad, b.ad);
        });
        return l;
    }

    /**
     * Arama anahtarı: büyük/küçük harf, İ/i/I/ı, şapka ve Türkçe harf (ç→c, ğ→g, ö→o, ş→s, ü→u) duyarsız; harf ve
     * rakam dışındaki her şey (boşluk, tire, kesme) atılır. Örn. "Âl-i İmrân" ve "ali imran" → "aliimran".
     */
    public static String normallestir(String s) {
        if (s == null) return "";
        StringBuilder on = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case 'İ': case 'I': case 'ı': on.append('i'); break;
                default: on.append(c);
            }
        }
        String d = Normalizer.normalize(on, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            if (Character.isLetterOrDigit(c)) sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /** Sorgu ilçe adı, il adı ya da "il ilçe" birleşiminde geçiyorsa eşleşir. Boş sorgu her şeyle eşleşir. */
    public static boolean eslesir(Ilce i, String sorgu) {
        String q = normallestir(sorgu);
        if (q.isEmpty()) return true;
        return normallestir(i.ad).contains(q) || normallestir(i.il).contains(q)
                || normallestir(i.il + i.ad).contains(q) || normallestir(i.ad + i.il).contains(q);
    }

    /**
     * Arama: eşleşenler; önce adı sorguyla başlayan ilçeler, sonra adında geçenler, sonra yalnız il adı eşleşenler;
     * her grup Türkçe sıralı.
     */
    public static List<Ilce> ara(Collection<Ilce> ilceler, String sorgu) {
        String q = normallestir(sorgu);
        List<Ilce> bas = new ArrayList<>(), icinde = new ArrayList<>(), diger = new ArrayList<>();
        for (Ilce i : ilceler) {
            if (!eslesir(i, sorgu)) continue;
            String a = normallestir(i.ad);
            if (a.startsWith(q)) bas.add(i);
            else if (a.contains(q)) icinde.add(i);
            else diger.add(i);
        }
        List<Ilce> s = new ArrayList<>(sirala(bas));
        s.addAll(sirala(icinde));
        s.addAll(sirala(diger));
        return s;
    }

    /** İki nokta arasındaki büyük daire mesafesi (km), Haversine formülü. */
    public static double haversineKm(double enlem1, double boylam1, double enlem2, double boylam2) {
        double f1 = Math.toRadians(enlem1), f2 = Math.toRadians(enlem2);
        double df = f2 - f1, dl = Math.toRadians(boylam2 - boylam1);
        double a = Math.sin(df / 2) * Math.sin(df / 2) + Math.cos(f1) * Math.cos(f2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * DUNYA_YARICAPI_KM * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    /** En yakın ilçe (Haversine). Liste boşsa boş. */
    public static Optional<Ilce> enYakin(Collection<Ilce> ilceler, double enlem, double boylam) {
        Ilce en = null;
        double enMesafe = Double.MAX_VALUE;
        for (Ilce i : ilceler) {
            double m = haversineKm(enlem, boylam, i.enlem, i.boylam);
            if (m < enMesafe) {
                enMesafe = m;
                en = i;
            }
        }
        return Optional.ofNullable(en);
    }
}
