package org.ezancr.app;

import org.ezancr.app.core.GunCizelgesi;
import org.ezancr.app.core.GunlukVakitler;
import org.ezancr.app.core.Ilce;
import org.ezancr.app.core.Vakit;
import org.ezancr.app.core.VakitServisi;

import java.time.Instant;
import java.util.Optional;

/**
 * Widget'ların ve kalıcı bildirimin gösterdiği an görüntüsü. Uygulamanın kendisiyle aynı çekirdekten
 * ({@link VakitServisi#kaynak()} + {@link GunCizelgesi}) hesaplanır: aralarında vakit/ilçe uyuşmazlığı olamaz.
 */
final class WidgetVerisi {
    final boolean ok;
    /** ok değilse gösterilecek kısa metin. */
    final String mesaj;
    final String ilceAdi;
    final String siradakiAd;
    final String siradakiSaat;
    final int siradaki;
    final long hedefMs;
    /** Sıradaki vaktin günündeki 6 vakit (yatsı sonrasında yarının listesi: İmsak vurgusu tutarlı olsun). */
    final String[] saatler;
    final boolean yaklasik;

    private WidgetVerisi(boolean ok, String mesaj, String ilceAdi, String siradakiAd, String siradakiSaat,
                         int siradaki, long hedefMs, String[] saatler, boolean yaklasik) {
        this.ok = ok;
        this.mesaj = mesaj;
        this.ilceAdi = ilceAdi;
        this.siradakiAd = siradakiAd;
        this.siradakiSaat = siradakiSaat;
        this.siradaki = siradaki;
        this.hedefMs = hedefMs;
        this.saatler = saatler;
        this.yaklasik = yaklasik;
    }

    static WidgetVerisi hata(String mesaj) {
        return new WidgetVerisi(false, mesaj, "", "", "", -1, 0, new String[] {"--:--", "--:--", "--:--", "--:--",
                "--:--", "--:--"}, false);
    }

    static WidgetVerisi hesapla(VakitServisi s, String ilceId, Instant simdi) {
        if (ilceId == null) return hata("İlçe seçin");
        Optional<Ilce> ilce = s.kaynak().bul(ilceId);
        if (!ilce.isPresent()) return hata("İlçe seçin");
        Optional<GunCizelgesi.Durum> od = GunCizelgesi.hesapla(s.kaynak(), ilceId, simdi, ilce.get().zoneId());
        if (!od.isPresent()) return hata("Vakit yok");
        GunCizelgesi.Durum d = od.get();
        GunlukVakitler gun = d.siradakiGun.equals(d.bugun.tarih) ? d.bugun
                : s.kaynak().gunluk(ilceId, d.siradakiGun).orElse(d.bugun);
        String[] saatler = new String[6];
        for (Vakit v : Vakit.values()) saatler[v.ordinal()] = gun.saat(v);
        return new WidgetVerisi(true, null, ilce.get().ad, d.siradaki.ad, gun.saat(d.siradaki),
                d.siradaki.ordinal(), d.hedef.toInstant().toEpochMilli(), saatler, false);
    }
}
