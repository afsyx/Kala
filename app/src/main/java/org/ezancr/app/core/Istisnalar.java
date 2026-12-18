package org.ezancr.app.core;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Motorun üstüne uygulanan isteğe bağlı düzeltme tablosu ({@code assets/veri/istisnalar.csv}).
 * Biçim: {@code district_id,date,prayer,duzeltme_hhmm,motor_hhmm}; prayer: imsak|gunes|ogle|ikindi|aksam|yatsi.
 * Bir satır, o ilçenin o günündeki vakti {@code duzeltme_hhmm} ile değiştirir.
 */
public final class Istisnalar {
    public static final String BASLIK = "district_id,date,prayer,duzeltme_hhmm,motor_hhmm";
    public static final Istisnalar BOS = new Istisnalar(Collections.<String, Integer>emptyMap());

    private static final String[] VAKIT_ADLARI = {"imsak", "gunes", "ogle", "ikindi", "aksam", "yatsi"};

    /** Anahtar: "ilçe|tarih|vakit sırası" → dakika. */
    private final Map<String, Integer> tablo;

    private Istisnalar(Map<String, Integer> tablo) {
        this.tablo = tablo;
    }

    public int boyut() {
        return tablo.size();
    }

    private static String anahtar(String ilceId, LocalDate tarih, int vakit) {
        return ilceId + '|' + tarih + '|' + vakit;
    }

    /** Varsa düzeltmeleri dakika dizisine uygular. */
    void uygula(String ilceId, LocalDate tarih, int[] dakikalar) {
        if (tablo.isEmpty()) return;
        for (int k = 0; k < 6; k++) {
            Integer d = tablo.get(anahtar(ilceId, tarih, k));
            if (d != null) dakikalar[k] = d;
        }
    }

    /** CSV metnini okur; bozuk satırda {@link IllegalArgumentException} (satır numarasıyla). */
    public static Istisnalar oku(String csv) {
        String[] satirlar = csv.replace("\r", "").split("\n");
        if (satirlar.length == 0 || !satirlar[0].replace(String.valueOf((char) 0xFEFF), "").trim().equals(BASLIK)) {
            throw new IllegalArgumentException("İstisna tablosu başlığı beklenen biçimde değil");
        }
        Map<String, Integer> m = new HashMap<>();
        for (int n = 1; n < satirlar.length; n++) {
            String s = satirlar[n].trim();
            if (s.isEmpty()) continue;
            String[] a = s.split(",", -1);
            if (a.length != 5) throw new IllegalArgumentException("İstisna satırı " + (n + 1) + ": 5 alan gerekir");
            int vakit = -1;
            for (int k = 0; k < 6; k++) if (VAKIT_ADLARI[k].equals(a[2].trim())) vakit = k;
            int dk = GunlukVakitler.saatOku(a[3].trim());
            LocalDate t;
            try {
                t = LocalDate.parse(a[1].trim());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("İstisna satırı " + (n + 1) + ": geçersiz tarih");
            }
            if (vakit < 0 || dk < 0 || a[0].trim().isEmpty()) {
                throw new IllegalArgumentException("İstisna satırı " + (n + 1) + ": geçersiz vakit/saat/ilçe");
            }
            m.put(anahtar(a[0].trim(), t, vakit), dk);
        }
        return m.isEmpty() ? BOS : new Istisnalar(m);
    }
}
