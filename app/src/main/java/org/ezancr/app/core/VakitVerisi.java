package org.ezancr.app.core;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Doğrulanmış, değişmez bir vakit veri kümesi (bir JSON dosyasının içeriği). Biçim: {@code docs/VAKIT-JSON.md}.
 * Yalnız {@link #coz(String)} ile üretilir; o da tüm denetimler geçmeden nesne döndürmez.
 */
public final class VakitVerisi implements VakitKaynagi, IlceKatalogu {
    public static final String BICIM = "ezan-vakit";
    public static final int SURUM = 1;
    /** Bir dosyadaki en fazla gün sayısı (~3 yıl). */
    public static final int EN_FAZLA_GUN = 1100;
    public static final int EN_FAZLA_ILCE = 5000;
    /** Aynı vaktin ardışık iki gün arasındaki en büyük değişimi (dakika). Aşan veri bozuk sayılır. */
    public static final int GUNLUK_DEGISIM_SINIRI = 5;

    public final LocalDate baslangic;
    public final LocalDate bitis;
    public final String aciklama;
    private final int gunSayisi;
    private final Map<String, Ilce> ilceler;
    /** ilçe → gunSayisi*6 dakika. */
    private final Map<String, short[]> vakitler;
    /** null ya da gunSayisi uzunluğunda. */
    private final HicriTarih[] hicri;

    private VakitVerisi(LocalDate baslangic, LocalDate bitis, String aciklama, Map<String, Ilce> ilceler,
                        Map<String, short[]> vakitler, HicriTarih[] hicri) {
        this.baslangic = baslangic;
        this.bitis = bitis;
        this.aciklama = aciklama;
        this.gunSayisi = (int) ChronoUnit.DAYS.between(baslangic, bitis) + 1;
        this.ilceler = Collections.unmodifiableMap(ilceler);
        this.vakitler = vakitler;
        this.hicri = hicri;
    }

    public int gunSayisi() {
        return gunSayisi;
    }

    public boolean kapsar(LocalDate t) {
        return !t.isBefore(baslangic) && !t.isAfter(bitis);
    }

    public List<Ilce> ilceler() {
        return Collections.unmodifiableList(new ArrayList<>(ilceler.values()));
    }

    @Override
    public Optional<Ilce> bul(String ilceId) {
        return Optional.ofNullable(ilceler.get(ilceId));
    }

    public boolean hicriVar() {
        return hicri != null;
    }

    public Optional<HicriTarih> hicri(LocalDate t) {
        if (hicri == null || !kapsar(t)) return Optional.empty();
        return Optional.of(hicri[(int) ChronoUnit.DAYS.between(baslangic, t)]);
    }

    @Override
    public Optional<GunlukVakitler> gunluk(String ilceId, LocalDate t) {
        short[] v = vakitler.get(ilceId);
        if (v == null || !kapsar(t)) return Optional.empty();
        int g = (int) ChronoUnit.DAYS.between(baslangic, t);
        int[] d = new int[6];
        for (int k = 0; k < 6; k++) d[k] = v[g * 6 + k];
        return Optional.of(new GunlukVakitler(ilceId, t, d, hicri == null ? null : hicri[g],
                GunlukVakitler.Kaynak.VERI));
    }

    // ---------------------------------------------------------------------------------------------------------
    // Ayrıştırma + doğrulama

    /**
     * JSON metnini ayrıştırır ve tümüyle doğrular. Herhangi bir sorun varsa {@link VeriHatasi} atar (Türkçe,
     * yer bilgili; en fazla {@link VeriHatasi#EN_FAZLA} madde). Kısmi sonuç asla dönmez.
     */
    public static VakitVerisi coz(String json) throws VeriHatasi {
        Object kok = Json.oku(json);
        if (!(kok instanceof Map)) throw new VeriHatasi("vakit verisi değil: {} gerekli");
        @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) kok;

        Object bicim = m.get("bicim");
        if (!BICIM.equals(bicim)) {
            throw new VeriHatasi("vakit verisi değil: \"bicim\" eksik");
        }
        Object surum = m.get("surum");
        if (!(surum instanceof Double) || ((Double) surum) != Math.rint((Double) surum)) {
            throw new VeriHatasi("\"surum\" geçersiz");
        }
        if (((Double) surum).intValue() != SURUM) {
            throw new VeriHatasi("sürüm " + ((Double) surum).intValue() + " desteklenmiyor");
        }
        LocalDate bas = tarih(m.get("baslangic"), "baslangic");
        LocalDate bit = tarih(m.get("bitis"), "bitis");
        if (bit.isBefore(bas)) throw new VeriHatasi("\"bitis\" \"baslangic\" tarihinden önce");
        long gun = ChronoUnit.DAYS.between(bas, bit) + 1;
        if (gun > EN_FAZLA_GUN) {
            throw new VeriHatasi("Aralık çok uzun (" + gun + " gün)");
        }
        int n = (int) gun;
        Object aciklamaO = m.get("aciklama");
        String aciklama = aciklamaO instanceof String ? (String) aciklamaO : "";

        List<String> hatalar = new ArrayList<>();

        HicriTarih[] hicri = null;
        if (m.containsKey("hicri") && m.get("hicri") != null) {
            hicri = hicriOku(m.get("hicri"), bas, n, hatalar);
        }

        Object ilcelerO = m.get("ilceler");
        if (!(ilcelerO instanceof List) || ((List<?>) ilcelerO).isEmpty()) {
            throw new VeriHatasi("\"ilceler\" boş");
        }
        List<?> liste = (List<?>) ilcelerO;
        if (liste.size() > EN_FAZLA_ILCE) throw new VeriHatasi("Çok fazla ilçe");

        Map<String, Ilce> ilceler = new LinkedHashMap<>();
        Map<String, short[]> vakitler = new HashMap<>();
        for (int k = 0; k < liste.size() && hatalar.size() < VeriHatasi.EN_FAZLA; k++) {
            ilceOku(liste.get(k), k, bas, n, ilceler, vakitler, hatalar);
        }
        if (!hatalar.isEmpty()) throw new VeriHatasi(hatalar);
        return new VakitVerisi(bas, bit, aciklama, ilceler, vakitler, hicri);
    }

    private static LocalDate tarih(Object o, String alan) throws VeriHatasi {
        if (!(o instanceof String)) throw new VeriHatasi(alan + " eksik");
        String s = (String) o;
        try {
            if (s.length() != 10) throw new DateTimeParseException("", s, 0);
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new VeriHatasi(alan + " geçerli bir tarih değil: " + s);
        }
    }

    private static HicriTarih[] hicriOku(Object o, LocalDate bas, int n, List<String> hatalar) {
        if (!(o instanceof List)) {
            hatalar.add("\"hicri\" liste olmalı");
            return null;
        }
        List<?> l = (List<?>) o;
        if (l.size() != n) {
            hatalar.add("\"hicri\" listesinde " + l.size() + " gün (" + n + " gerekli)");
            return null;
        }
        HicriTarih[] h = new HicriTarih[n];
        for (int g = 0; g < n && hatalar.size() < VeriHatasi.EN_FAZLA; g++) {
            Object e = l.get(g);
            h[g] = e instanceof String ? HicriTarih.oku((String) e) : null;
            if (h[g] == null) {
                hatalar.add("Hicri tarih " + bas.plusDays(g) + " geçersiz");
                continue;
            }
            if (g > 0 && h[g - 1] != null && !hicriArdisik(h[g - 1], h[g])) {
                hatalar.add("Hicri tarih " + bas.plusDays(g) + " ardışık değil");
            }
        }
        return h;
    }

    static boolean hicriArdisik(HicriTarih a, HicriTarih b) {
        if (b.yil == a.yil && b.ay == a.ay) return b.gun == a.gun + 1;
        if (b.gun != 1 || a.gun < 29) return false;
        if (a.ay == 12) return b.ay == 1 && b.yil == a.yil + 1;
        return b.ay == a.ay + 1 && b.yil == a.yil;
    }

    private static void ilceOku(Object o, int sira, LocalDate bas, int n, Map<String, Ilce> ilceler,
                                Map<String, short[]> vakitler, List<String> hatalar) {
        String yer = (sira + 1) + ". ilçe";
        if (!(o instanceof Map)) {
            hatalar.add(yer + ": {} gerekli");
            return;
        }
        Map<?, ?> m = (Map<?, ?>) o;
        String id = metin(m.get("id")), il = metin(m.get("il")), ad = metin(m.get("ad"));
        if (id == null || il == null || ad == null) {
            hatalar.add(yer + ": id/il/ad eksik");
            return;
        }
        yer = il + " / " + ad + " (" + id + ")";
        if (ilceler.containsKey(id)) {
            hatalar.add(yer + ": iki kez");
            return;
        }
        Double enlem = sayi(m.get("enlem")), boylam = sayi(m.get("boylam"));
        if (enlem == null || boylam == null || Math.abs(enlem) > 90 || Math.abs(boylam) > 180) {
            hatalar.add(yer + ": enlem/boylam geçersiz");
            return;
        }
        double rakim = 0;
        if (m.get("rakim") != null) {
            Double r = sayi(m.get("rakim"));
            if (r == null || r < -500 || r > 9000) {
                hatalar.add(yer + ": rakim geçersiz");
                return;
            }
            rakim = r;
        }
        Object vO = m.get("vakitler");
        if (!(vO instanceof List)) {
            hatalar.add(yer + ": vakitler eksik");
            return;
        }
        List<?> satirlar = (List<?>) vO;
        if (satirlar.size() != n) {
            hatalar.add(yer + ": " + satirlar.size() + " günlük vakit var (" + n + " gün gerekli)");
            return;
        }
        short[] d = new short[n * 6];
        int[] onceki = null;
        for (int g = 0; g < n; g++) {
            if (hatalar.size() >= VeriHatasi.EN_FAZLA) return;
            LocalDate t = bas.plusDays(g);
            int[] gunluk = satirOku(satirlar.get(g));
            if (gunluk == null) {
                hatalar.add(yer + ", " + t + ": okunamadı");
                onceki = null;
                continue;
            }
            if (!GunlukVakitler.siraliMi(gunluk)) {
                hatalar.add(yer + ", " + t + ": sırasız");
            }
            if (onceki != null) {
                for (int k = 0; k < 6; k++) {
                    int fark = Math.abs(gunluk[k] - onceki[k]);
                    if (fark > GUNLUK_DEGISIM_SINIRI) {
                        hatalar.add(yer + ", " + t + ": " + Vakit.ile(k).ad + " vakti " + fark + " dakika fark");
                        break;
                    }
                }
            }
            for (int k = 0; k < 6; k++) d[g * 6 + k] = (short) gunluk[k];
            onceki = gunluk;
        }
        Ilce ilce = new Ilce(id, il, ad, enlem, boylam, rakim);
        ilceler.put(id, ilce);
        vakitler.put(id, d);
    }

    /** "05:41 07:12 12:24 14:47 17:16 18:42" → 6 dakika; biçim bozuksa null. */
    static int[] satirOku(Object o) {
        if (!(o instanceof String)) return null;
        String s = (String) o;
        if (s.length() != 6 * 5 + 5) return null;
        int[] d = new int[6];
        for (int k = 0; k < 6; k++) {
            if (k > 0 && s.charAt(k * 6 - 1) != ' ') return null;
            d[k] = GunlukVakitler.saatOku(s.substring(k * 6, k * 6 + 5));
            if (d[k] < 0) return null;
        }
        return d;
    }

    private static String metin(Object o) {
        if (!(o instanceof String)) return null;
        String s = ((String) o).trim();
        return s.isEmpty() ? null : s;
    }

    private static Double sayi(Object o) {
        return o instanceof Double && !((Double) o).isNaN() && !((Double) o).isInfinite() ? (Double) o : null;
    }
}
