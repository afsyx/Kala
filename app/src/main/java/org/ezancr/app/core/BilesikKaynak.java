package org.ezancr.app.core;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Bileşik kaynak (uygulamanın tek gerçek kaynağı): o gün için kullanıcının içe aktardığı veri varsa o,
 * yoksa yerleşik {@link VakitMotoru}. Hicri tarih: veride o güne ait varsa veriden, yoksa astronomik Hicri
 * motorundan ({@link HicriTarih#hesapla}).
 *
 * <p>İlçe bilgisi (ad, koordinat) önce yerleşik katalogdan alınır; katalogda olmayan kimlikler içe aktarılan
 * dosyadan gelir. Böylece motor, aynı kimlikli bir dosya içe aktarılsa da katalogdaki doğrulanmış koordinatı
 * kullanır.
 */
public final class BilesikKaynak implements VakitKaynagi, IlceKatalogu {
    private final VeriDeposu depo;
    private final IlceKatalogu yerlesik;
    private final VakitMotoru motor;

    public BilesikKaynak(VeriDeposu depo, IlceKatalogu yerlesik, Istisnalar istisnalar) {
        this.depo = depo;
        this.yerlesik = yerlesik;
        this.motor = new VakitMotoru(this, istisnalar);
    }

    public VeriDeposu depo() {
        return depo;
    }

    @Override
    public Optional<Ilce> bul(String ilceId) {
        Optional<Ilce> i = yerlesik.bul(ilceId);
        return i.isPresent() || depo == null ? i : depo.bul(ilceId);
    }

    @Override
    public String veriKimligi(String ilceId) {
        return yerlesik.veriKimligi(ilceId);
    }

    /** Birleşik ilçede (ör. Çankaya) üst kaydın (9206) verisi: içe aktarılan veri, istisna ve motor dahil. */
    @Override
    public Optional<GunlukVakitler> gunluk(String ilceId, LocalDate tarih) {
        ilceId = veriKimligi(ilceId);
        Optional<GunlukVakitler> g = depo == null ? Optional.<GunlukVakitler>empty() : depo.gunluk(ilceId, tarih);
        if (!g.isPresent()) g = motor.gunluk(ilceId, tarih);
        if (!g.isPresent()) return g;
        GunlukVakitler v = g.get();
        if (v.hicri != null) return g;
        return Optional.of(v.hicriIle(hicri(tarih)));
    }

    /** O günün Hicri tarihi: içe aktarılan veriden, yoksa astronomik Hicri motorundan. */
    public HicriTarih hicri(LocalDate tarih) {
        if (depo != null) {
            Optional<HicriTarih> h = depo.hicri(tarih);
            if (h.isPresent()) return h.get();
        }
        return HicriTarih.hesapla(tarih);
    }
}
