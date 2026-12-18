package org.ezancr.app.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Testler için içe aktarım dosyası üretici: vakitler yerleşik motordan ({@link VakitMotoru}) üretilir. Kimlikler
 * katalogda olmayan test kimlikleridir ("T01" …); koordinatlar il merkezlerinin yaklaşık değerleridir.
 */
final class SentetikVeri {
    private SentetikVeri() {}

    static final Ilce KADIKOY = new Ilce("T01", "İstanbul", "Kadıköy", 40.99, 29.03, 0);
    static final Ilce CANKAYA = new Ilce("T02", "Ankara", "Çankaya", 39.92, 32.85, 0);
    static final Ilce IPEKYOLU = new Ilce("T03", "Van", "İpekyolu", 38.50, 43.38, 0);
    static final Ilce EDIRNE = new Ilce("T04", "Edirne", "Merkez", 41.68, 26.56, 0);

    static List<Ilce> ilceler() {
        return Arrays.asList(KADIKOY, CANKAYA, IPEKYOLU, EDIRNE);
    }

    static final VakitMotoru MOTOR = new VakitMotoru(IlceKatalogu.BOS, Istisnalar.BOS);

    /** [bas, bit] aralığında JSON metni. hicri = true ise resmî Hicri tablosunu (ya da tahminini) "veri" gibi yazar. */
    static String json(List<Ilce> ilceler, LocalDate bas, LocalDate bit, boolean hicri) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"bicim\": \"ezan-vakit\",\n  \"surum\": 1,\n  \"aciklama\": \"SENTETİK test verisi\",\n");
        sb.append("  \"baslangic\": \"").append(bas).append("\",\n  \"bitis\": \"").append(bit).append("\",\n");
        if (hicri) {
            sb.append("  \"hicri\": [");
            String ayrac = "";
            for (LocalDate t = bas; !t.isAfter(bit); t = t.plusDays(1)) {
                HicriTarih h = HicriTarih.hesapla(t);
                sb.append(ayrac).append('"').append(String.format(Locale.ROOT, "%04d-%02d-%02d", h.yil, h.ay, h.gun))
                        .append('"');
                ayrac = ", ";
            }
            sb.append("],\n");
        }
        sb.append("  \"ilceler\": [\n");
        for (int k = 0; k < ilceler.size(); k++) {
            Ilce i = ilceler.get(k);
            sb.append("    {\"id\": \"").append(i.id).append("\", \"il\": \"").append(i.il).append("\", \"ad\": \"")
                    .append(i.ad).append("\", \"enlem\": ").append(i.enlem).append(", \"boylam\": ").append(i.boylam)
                    .append(", \"rakim\": ").append(i.rakim).append(",\n     \"vakitler\": [\n");
            for (String s : satirlar(i, bas, bit)) sb.append("       \"").append(s).append("\",\n");
            sb.setLength(sb.length() - 2);
            sb.append("\n     ]}").append(k + 1 < ilceler.size() ? ",\n" : "\n");
        }
        sb.append("  ]\n}\n");
        return sb.toString();
    }

    static List<String> satirlar(Ilce i, LocalDate bas, LocalDate bit) {
        List<String> l = new ArrayList<>();
        for (LocalDate t = bas; !t.isAfter(bit); t = t.plusDays(1)) {
            GunlukVakitler g = MOTOR.hesapla(i, t).get();
            StringBuilder s = new StringBuilder();
            for (Vakit v : Vakit.values()) s.append(v == Vakit.IMSAK ? "" : " ").append(g.saat(v));
            l.add(s.toString());
        }
        return l;
    }
}
