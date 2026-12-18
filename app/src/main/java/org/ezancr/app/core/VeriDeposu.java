package org.ezancr.app.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * İçe aktarılmış vakit verilerinin tutulduğu yer ("içe aktarılmış veri kaynağı").
 *
 * <p>Birden çok veri kümesi (ör. 2027 ve 2028 dosyaları) birlikte tutulur; aynı tarih birden çok kümede varsa en son
 * içe aktarılan geçerlidir. Böylece Aralık'ta gelecek yılın dosyası alındığında bu yılın kalan günleri kaybolmaz.
 *
 * <p><b>Atomiklik:</b> {@link #iceAktar(String)} önce dosyayı tümüyle ayrıştırıp doğrular; ancak hepsi geçerse yeni,
 * değişmez bir liste tek bir {@link AtomicReference} değişimiyle yayımlanır. Hata olursa mevcut veri hiç değişmez.
 * Okuyucular her zaman tutarlı bir anlık görüntü görür (kilitsiz).
 *
 * <p>Kalıcı saklama (dosyaya yazma) bu sınıfın işi değildir; Android adaptörü ham JSON'u ancak bu yöntem başarılı
 * olduktan sonra geçici dosya + atomik yeniden adlandırma ile kaydetmeli ve açılışta {@link #iceAktar} ile yüklemelidir.
 */
public final class VeriDeposu implements VakitKaynagi, IlceKatalogu {
    /** En fazla bu kadar veri kümesi tutulur; daha eskiler bırakılır. */
    public static final int EN_FAZLA_KUME = 4;

    /** En yeni başta. */
    private final AtomicReference<List<VakitVerisi>> kumeler =
            new AtomicReference<>(Collections.<VakitVerisi>emptyList());

    /**
     * JSON'u doğrulayıp ekler. Başarısızsa {@link VeriHatasi} atar ve depo hiç değişmez.
     *
     * @return eklenen veri kümesi (özet göstermek için)
     */
    public VakitVerisi iceAktar(String json) throws VeriHatasi {
        VakitVerisi yeni = VakitVerisi.coz(json); // tüm denetimler burada; hata → istisna, depo dokunulmadı
        ekle(yeni);
        return yeni;
    }

    /** Doğrulanmış bir kümeyi atomik olarak ekler. */
    public void ekle(VakitVerisi yeni) {
        while (true) {
            List<VakitVerisi> eski = kumeler.get();
            List<VakitVerisi> l = new ArrayList<>(EN_FAZLA_KUME);
            l.add(yeni);
            for (VakitVerisi v : eski) {
                if (l.size() >= EN_FAZLA_KUME) break;
                // Yenisinin tarih aralığı ve ilçeleri tarafından tamamen örtülen eski küme gereksiz.
                if (ortuluyor(v, yeni)) continue;
                l.add(v);
            }
            if (kumeler.compareAndSet(eski, Collections.unmodifiableList(l))) return;
        }
    }

    private static boolean ortuluyor(VakitVerisi eski, VakitVerisi yeni) {
        if (eski.baslangic.isBefore(yeni.baslangic) || eski.bitis.isAfter(yeni.bitis)) return false;
        for (Ilce i : eski.ilceler()) if (!yeni.bul(i.id).isPresent()) return false;
        return true;
    }

    /** Tüm veriyi siler (ör. "veriyi sıfırla"). */
    public void temizle() {
        kumeler.set(Collections.<VakitVerisi>emptyList());
    }

    /** Anlık görüntü (en yeni başta). */
    public List<VakitVerisi> kumeler() {
        return kumeler.get();
    }

    public boolean bos() {
        return kumeler.get().isEmpty();
    }

    @Override
    public Optional<GunlukVakitler> gunluk(String ilceId, LocalDate tarih) {
        for (VakitVerisi v : kumeler.get()) {
            Optional<GunlukVakitler> g = v.gunluk(ilceId, tarih);
            if (g.isPresent()) return g;
        }
        return Optional.empty();
    }

    /** Veride o güne ait Hicri tarih varsa (ilçeden bağımsız). */
    public Optional<HicriTarih> hicri(LocalDate tarih) {
        for (VakitVerisi v : kumeler.get()) {
            Optional<HicriTarih> h = v.hicri(tarih);
            if (h.isPresent()) return h;
        }
        return Optional.empty();
    }

    @Override
    public Optional<Ilce> bul(String ilceId) {
        for (VakitVerisi v : kumeler.get()) {
            Optional<Ilce> i = v.bul(ilceId);
            if (i.isPresent()) return i;
        }
        return Optional.empty();
    }

    /** Tüm kümelerdeki ilçeler (aynı kimlikte en yeni küme geçerli). */
    public List<Ilce> ilceler() {
        Map<String, Ilce> m = new LinkedHashMap<>();
        for (VakitVerisi v : kumeler.get()) for (Ilce i : v.ilceler()) if (!m.containsKey(i.id)) m.put(i.id, i);
        return new ArrayList<>(m.values());
    }

    /** İlçe için veri bulunan son gün (yoksa boş). Ayarlar ekranında "takvim şu tarihe kadar" için. */
    public Optional<LocalDate> sonGun(String ilceId) {
        LocalDate son = null;
        for (VakitVerisi v : kumeler.get()) {
            if (v.bul(ilceId).isPresent() && (son == null || v.bitis.isAfter(son))) son = v.bitis;
        }
        return Optional.ofNullable(son);
    }
}
