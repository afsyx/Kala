package org.ezancr.app.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Arayüz köprüsünün arkasındaki saf Java servis (Android'den bağımsız; JVM'de test edilir).
 *
 * <ul>
 *   <li>Tek gerçek kaynak: {@link BilesikKaynak} (içe aktarılmış veri → yoksa yerleşik {@link VakitMotoru}).</li>
 *   <li>İlçeler: yerleşik katalog ({@link IlceListesi}, 869 temel vakit noktası + 130 birleşik ilçe) + içe aktarılan dosyalarda olup
 *       katalogda olmayan kimlikler.</li>
 *   <li>Kalıcı saklama: başarıyla doğrulanan her JSON dosyası uygulamanın özel dizinine <b>atomik</b> yazılır (geçici
 *       dosya + fsync + {@code ATOMIC_MOVE}); açılışta sırayla (eskiden yeniye) yeniden yüklenir. Depodan düşen
 *       kümelerin dosyaları silinir.</li>
 *   <li>Köprü yanıtları sade JSON metinleridir (bkz. {@code assets/bridge.js} başındaki API belgesi).</li>
 * </ul>
 */
public final class VakitServisi {
    /** İçe aktarılacak dosyanın en büyük boyutu (bayt). Tüm Türkiye yıllık dosyası ~13–16 MB. */
    public static final int EN_BUYUK_DOSYA = 64 * 1024 * 1024;
    /** Tek seferde istenebilecek en fazla gün (imsakiye). */
    public static final int EN_FAZLA_GUN_ISTEGI = 400;

    private static final String ONEK = "veri-";
    private static final String UZANTI = ".json";

    private final File dizin;
    private final VeriDeposu depo;
    private final BilesikKaynak kaynak;
    private final Map<VakitVerisi, File> dosyalar;
    private final List<String> acilisUyarilari;
    private final IlceListesi katalog;
    private int sonSira;

    private VakitServisi(File dizin, VeriDeposu depo, IlceListesi katalog, Istisnalar istisnalar) {
        this.dizin = dizin;
        this.depo = depo;
        this.dosyalar = depo == null ? null : new IdentityHashMap<VakitVerisi, File>();
        this.acilisUyarilari = depo == null ? null : new ArrayList<String>();
        this.katalog = katalog == null ? IlceListesi.BOS : katalog;
        this.kaynak = new BilesikKaynak(depo, this.katalog, istisnalar);
    }

    /** Yalnız yerleşik astronomik motor ve katalog ile servis kurar (harici JSON deposu yok). */
    public static VakitServisi hesap(IlceListesi katalog, Istisnalar istisnalar) {
        return new VakitServisi(null, null, katalog, istisnalar);
    }

    /**
     * Servisi kurar ve dizindeki kayıtlı (içe aktarılmış) dosyaları eskiden yeniye yükler. Bozuk kayıtlı dosya
     * ".bozuk" uzantısıyla kenara alınır, açılış sürer.
     *
     * @param dizin uygulamanın özel veri dizini (yoksa oluşturulur); null ise kalıcı saklama yok (testler)
     * @param katalog yerleşik ilçe kataloğu (APK: assets/veri/ilceler.csv)
     * @param istisnalar motor düzeltme tablosu (APK: assets/veri/istisnalar.csv)
     */
    public static VakitServisi ac(File dizin, IlceListesi katalog, Istisnalar istisnalar) {
        VakitServisi s = new VakitServisi(dizin, new VeriDeposu(), katalog, istisnalar);
        if (dizin != null) s.kayitlilariYukle();
        return s;
    }

    public IlceListesi katalog() {
        return katalog;
    }

    public BilesikKaynak kaynak() {
        return kaynak;
    }

    public VeriDeposu depo() {
        return depo;
    }

    /** Açılışta karşılaşılan sorunlar (ör. bozuk kayıtlı dosya). */
    public synchronized List<String> acilisUyarilari() {
        return new ArrayList<>(acilisUyarilari);
    }

    // ---------------------------------------------------------------------------------------- Kalıcı saklama

    private synchronized void kayitlilariYukle() {
        if (!dizin.isDirectory() && !dizin.mkdirs()) {
            acilisUyarilari.add("Veri dizini oluşturulamadı.");
            return;
        }
        File[] l = dizin.listFiles();
        if (l == null) return;
        List<File> veri = new ArrayList<>();
        for (File f : l) {
            String ad = f.getName();
            if (ad.endsWith(".tmp")) {
                // Yarıda kalmış yazma: asıl dosya hiç oluşmadı (rename atomik), güvenle silinir.
                if (!f.delete()) acilisUyarilari.add("Geçici dosya silinemedi: " + ad);
            } else if (ad.startsWith(ONEK) && ad.endsWith(UZANTI)) {
                veri.add(f);
            }
        }
        veri.sort((a, b) -> Integer.compare(sira(a), sira(b)));
        for (File f : veri) {
            sonSira = Math.max(sonSira, sira(f));
            try {
                VakitVerisi v = VakitVerisi.coz(oku(f));
                depo.ekle(v);
                dosyalar.put(v, f);
            } catch (VeriHatasi | IOException e) {
                File bozuk = new File(dizin, f.getName() + ".bozuk");
                boolean tasindi = f.renameTo(bozuk);
                acilisUyarilari.add("Kayıtlı vakit dosyası okunamadı" + (tasindi ? " ve kenara alındı" : "")
                        + ": " + e.getMessage());
            }
        }
        artiklariSil();
    }

    private static int sira(File f) {
        String ad = f.getName();
        try {
            return Integer.parseInt(ad.substring(ONEK.length(), ad.length() - UZANTI.length()));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    private static String oku(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return utf8(in, EN_BUYUK_DOSYA);
        }
    }

    /** Akışı UTF-8 metin olarak okur; sınırı aşarsa IOException (Türkçe mesaj). */
    public static String utf8(InputStream in, int sinir) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(1 << 16);
        byte[] b = new byte[1 << 16];
        int n;
        while ((n = in.read(b)) > 0) {
            if (o.size() + n > sinir) {
                throw new IOException("Dosya çok büyük (en fazla " + (sinir / (1024 * 1024)) + " MB).");
            }
            o.write(b, 0, n);
        }
        java.nio.charset.CharsetDecoder d = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
        try {
            return d.decode(java.nio.ByteBuffer.wrap(o.toByteArray())).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            throw new IOException("Dosya UTF-8 metin değil (vakit verisi bir JSON metin dosyası olmalı).");
        }
    }

    /** Atomik yazma: geçici dosya → fsync → aynı dizinde atomik yeniden adlandırma. */
    static void atomikYaz(File hedef, byte[] icerik) throws IOException {
        File tmp = new File(hedef.getParentFile(), hedef.getName() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(icerik);
            o.getFD().sync();
        }
        try {
            Files.move(tmp.toPath(), hedef.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            if (!tmp.delete()) tmp.deleteOnExit();
            throw e;
        }
    }

    /** Depodan düşmüş kümelerin dosyalarını siler. */
    private void artiklariSil() {
        List<VakitVerisi> canli = depo.kumeler();
        List<VakitVerisi> sil = new ArrayList<>();
        for (VakitVerisi v : dosyalar.keySet()) {
            boolean var = false;
            for (VakitVerisi c : canli) if (c == v) var = true;
            if (!var) sil.add(v);
        }
        for (VakitVerisi v : sil) {
            File f = dosyalar.remove(v);
            if (f != null && !f.delete()) f.deleteOnExit();
        }
    }

    // ---------------------------------------------------------------------------------------- İçe aktarım

    /**
     * JSON metnini doğrular, kalıcı olarak kaydeder ve etkinleştirir. Herhangi bir adım başarısızsa mevcut veri
     * (bellek ve disk) değişmez.
     *
     * @return {"ok":true,"aciklama":..,"baslangic":..,"bitis":..,"ilceSayisi":..} ya da
     *         {"ok":false,"hata":"..","ayrintilar":[..]}
     */
    public synchronized String iceAktarJson(String json) {
        VakitVerisi v;
        try {
            v = VakitVerisi.coz(json);
        } catch (VeriHatasi e) {
            return hataJson(e.getMessage(), e.ayrintilar());
        }
        if (dizin != null) {
            File f = new File(dizin, String.format(java.util.Locale.ROOT, "%s%06d%s", ONEK, sonSira + 1, UZANTI));
            try {
                if (!dizin.isDirectory() && !dizin.mkdirs()) throw new IOException("Veri dizini oluşturulamadı.");
                atomikYaz(f, json.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                return hataJson("Dosya kaydedilemedi (mevcut veri değişmedi): " + e.getMessage(),
                        java.util.Collections.<String>emptyList());
            }
            sonSira++;
            dosyalar.put(v, f);
        }
        depo.ekle(v);
        if (dizin != null) artiklariSil();
        return new JsonYazici().nesne().a("ok", true).a("aciklama", v.aciklama == null ? "" : v.aciklama)
                .a("baslangic", v.baslangic.toString()).a("bitis", v.bitis.toString())
                .a("ilceSayisi", v.ilceler().size()).nesneBitir().toString();
    }

    private static String hataJson(String hata) {
        return hataJson(hata, java.util.Collections.<String>emptyList());
    }

    public static String hataJson(String hata, List<String> ayrintilar) {
        JsonYazici j = new JsonYazici().nesne().a("ok", false).a("hata", hata).ad("ayrintilar").dizi();
        for (String a : ayrintilar) j.d(a);
        return j.diziBitir().nesneBitir().toString();
    }

    // ---------------------------------------------------------------------------------------- İl / ilçe

    private Collection<Ilce> tumIlceler() {
        List<Ilce> l = katalog.secilebilirIlceler();
        if (depo == null) return l;
        List<Ilce> tum = new ArrayList<>(l);
        for (Ilce i : depo.ilceler()) if (!katalog.bul(i.id).isPresent()) tum.add(i);
        return tum;
    }

    private static void ilceYaz(JsonYazici j, Ilce i) {
        j.nesne().a("id", i.id).a("il", i.il).a("ad", i.ad).a("enlem", i.enlem).a("boylam", i.boylam);
        if (i.ust != null) j.a("ust", i.ust);
        j.nesneBitir();
    }

    /** Tüm seçilebilir ilçeler (birleşik ilçeler dahil, gizli büyükşehir şemsiyeleri hariç), tr-TR sıralı. */
    public String ilcelerJson() {
        JsonYazici j = new JsonYazici().dizi();
        for (Ilce i : IlceAraci.sirala(tumIlceler())) ilceYaz(j, i);
        return j.diziBitir().toString();
    }

    /** İ/ı ve şapka duyarsız arama ({@link IlceAraci#ara}). */
    public String araJson(String sorgu) {
        JsonYazici j = new JsonYazici().dizi();
        for (Ilce i : IlceAraci.ara(tumIlceler(), sorgu)) ilceYaz(j, i);
        return j.diziBitir().toString();
    }

    /** Tek ilçe ya da null. */
    public String ilceJson(String id) {
        Optional<Ilce> i = kaynak.bul(id);
        if (!i.isPresent()) return "null";
        JsonYazici j = new JsonYazici();
        ilceYaz(j, i.get());
        return j.toString();
    }

    /** Seçili ilçe/şehrin saat dilimi; bulunamazsa Türkiye. */
    public java.time.ZoneId bolge(String ilceId) {
        if (ilceId == null) return VakitMotoru.TURKIYE;
        Optional<Ilce> i = kaynak.bul(ilceId);
        return i.isPresent() ? i.get().zoneId() : VakitMotoru.TURKIYE;
    }

    /** {"ilce":{…},"mesafeKm":…} ya da null (hiç ilçe yoksa). */
    public String enYakinJson(double enlem, double boylam) {
        Optional<Ilce> i = IlceAraci.enYakin(tumIlceler(), enlem, boylam);
        if (!i.isPresent()) return "null";
        double km = IlceAraci.haversineKm(enlem, boylam, i.get().enlem, i.get().boylam);
        Ilce secilen = IlceTakibi.konumIlcesi(i.get(), enlem, boylam, km, java.time.ZoneId.systemDefault().getId());
        JsonYazici j = new JsonYazici().nesne().ad("ilce");
        ilceYaz(j, secilen);
        return j.a("mesafeKm", km).nesneBitir().toString();
    }

    /** Konuma göre kullanımda ilçe kararı ({@link IlceTakibi}); şimdiki ilçe kimliği bilinmiyorsa yokmuş gibi. */
    public IlceTakibi.Karar takipKarari(String mevcutId, double enlem, double boylam, double dogrulukM, boolean zorla) {
        Ilce mevcut = mevcutId == null ? null : kaynak.bul(mevcutId).orElse(null);
        return IlceTakibi.karar(mevcut, tumIlceler(), enlem, boylam, dogrulukM, zorla, java.time.ZoneId.systemDefault().getId());
    }

    // ---------------------------------------------------------------------------------------- Vakitler

    private HicriTarih hicri(LocalDate t) {
        return kaynak.hicri(t);
    }

    private static void hicriYaz(JsonYazici j, HicriTarih h) {
        if (h == null) {
            j.bos();
            return;
        }
        j.nesne().a("yil", h.yil).a("ay", h.ay).a("gun", h.gun).a("ayAdi", h.ayAdi()).a("yaklasik", h.yaklasik)
                .nesneBitir();
    }

    private static void vakitlerYaz(JsonYazici j, GunlukVakitler g) {
        j.dizi();
        for (Vakit v : Vakit.values()) j.d(g.saat(v));
        j.diziBitir();
    }

    /**
     * Ana ekran durumu. Zaman: {@code simdiMs} (epoch ms; cihaz saati). Saat dilimi seçili konumdan alınır.
     *
     * @return {"ok":true,"ilce":{…},"tarih":"YYYY-AA-GG","hicri":{…},"vakitler":[6×"SS:DD"],
     *         "aktif":0–5,"aktifGun":"…","aktifBaslangic":ms,"siradaki":0–5,"siradakiGun":"…","hedef":ms,
     *         "veri":bool} ya da {"ok":false,"hata":"…"}. veri: bugünün vakitleri içe aktarılan dosyadan.
     */
    public String durumJson(String ilceId, long simdiMs) {
        Optional<Ilce> ilce = ilceId == null ? Optional.<Ilce>empty() : kaynak.bul(ilceId);
        if (!ilce.isPresent()) return hataJson("İlçe bulunamadı.");
        Optional<GunCizelgesi.Durum> od = GunCizelgesi.hesapla(kaynak, ilceId, Instant.ofEpochMilli(simdiMs), ilce.get().zoneId());
        if (!od.isPresent()) return hataJson("Bu ilçe için vakit hesaplanamadı.");
        GunCizelgesi.Durum d = od.get();
        JsonYazici j = new JsonYazici().nesne().a("ok", true).ad("ilce");
        ilceYaz(j, ilce.get());
        j.a("tarih", d.bugun.tarih.toString()).ad("hicri");
        hicriYaz(j, d.bugun.hicri);
        j.ad("vakitler");
        vakitlerYaz(j, d.bugun);
        j.a("aktif", d.aktif.ordinal()).a("aktifGun", d.aktifGun.toString())
                .a("aktifBaslangic", d.aktifBaslangic.toInstant().toEpochMilli())
                .a("siradaki", d.siradaki.ordinal()).a("siradakiGun", d.siradakiGun.toString())
                .a("hedef", d.hedef.toInstant().toEpochMilli())
                .a("veri", d.bugun.kaynak == GunlukVakitler.Kaynak.VERI);
        return j.nesneBitir().toString();
    }

    /**
     * Gün aralığı (imsakiye). {"ok":true,"gunler":[{"tarih":"…","hicri":{…},"vakitler":[…],"veri":bool}, …]}.
     * En fazla {@link #EN_FAZLA_GUN_ISTEGI} gün.
     */
    public String gunlerJson(String ilceId, String bas, String bit) {
        LocalDate b, e;
        try {
            b = LocalDate.parse(bas);
            e = LocalDate.parse(bit);
        } catch (DateTimeParseException | NullPointerException x) {
            return hataJson("Geçersiz tarih.");
        }
        if (e.isBefore(b) || ChronoUnit.DAYS.between(b, e) >= EN_FAZLA_GUN_ISTEGI) {
            return hataJson("Geçersiz tarih aralığı.");
        }
        if (ilceId == null || !kaynak.bul(ilceId).isPresent()) {
            return hataJson("İlçe bulunamadı.");
        }
        JsonYazici j = new JsonYazici().nesne().a("ok", true).ad("gunler").dizi();
        for (LocalDate t = b; !t.isAfter(e); t = t.plusDays(1)) {
            Optional<GunlukVakitler> g = kaynak.gunluk(ilceId, t);
            j.nesne().a("tarih", t.toString()).ad("hicri");
            hicriYaz(j, g.isPresent() ? g.get().hicri : hicri(t));
            j.ad("vakitler");
            if (g.isPresent()) vakitlerYaz(j, g.get());
            else j.bos();
            j.a("veri", g.isPresent() && g.get().kaynak == GunlukVakitler.Kaynak.VERI).nesneBitir();
        }
        return j.diziBitir().nesneBitir().toString();
    }

    /**
     * İçinde bulunulan ya da sıradaki Ramazan ayının Miladi aralığı (Hicri veriden; yoksa yaklaşık).
     * {"baslangic":"…","bitis":"…","hicriYil":…,"yaklasik":bool,"buton":bool}. {@code buton}: ana ekrandaki İmsakiye
     * düğmesi görünür mü (Ramazan içinde ya da başına {@link #IMSAKIYE_ONCE_GUN} gün ya da daha az kala).
     */
    public String ramazanJson(long simdiMs) {
        return ramazanJson(simdiMs, null);
    }

    public String ramazanJson(long simdiMs, String ilceId) {
        LocalDate bugun = Instant.ofEpochMilli(simdiMs).atZone(bolge(ilceId)).toLocalDate();
        LocalDate t = bugun;
        HicriTarih h = hicri(t);
        if (h.ay != 9) {
            // Gün gün yürümek yerine motordan sıradaki 1 Ramazan'a atla (yalnız 2–3 ay başı hesaplanır), sonra
            // içe aktarılan veri farklı derse birkaç gün içinde düzelt.
            LocalDate aday = LocalDate.ofEpochDay(HicriMotoru.miladi(h.ay < 9 ? h.yil : h.yil + 1, 9, 1));
            t = aday.isAfter(bugun) ? aday : bugun.plusDays(1);
            int n = 0;
            while (hicri(t.minusDays(1)).ay == 9 && n++ < 5) t = t.minusDays(1);
            n = 0;
            while (hicri(t).ay != 9 && n++ < 400) t = t.plusDays(1);
        } else {
            while (hicri(t.minusDays(1)).ay == 9) t = t.minusDays(1);
        }
        LocalDate bas = t, bit = t;
        boolean yaklasik = hicri(t).yaklasik;
        while (hicri(bit.plusDays(1)).ay == 9 && ChronoUnit.DAYS.between(bas, bit) < 31) {
            bit = bit.plusDays(1);
            yaklasik |= hicri(bit).yaklasik;
        }
        return new JsonYazici().nesne().a("baslangic", bas.toString()).a("bitis", bit.toString())
                .a("hicriYil", hicri(bas).yil).a("yaklasik", yaklasik)
                .a("buton", !bugun.isBefore(bas.minusDays(IMSAKIYE_ONCE_GUN)) && !bugun.isAfter(bit))
                .nesneBitir().toString();
    }

    /** Ramazan'a kaç gün kala ana ekranda İmsakiye düğmesi görünür. */
    public static final int IMSAKIYE_ONCE_GUN = 7;

    /**
     * Vakit verisi özeti (Ayarlar). {"kumeler":[{aciklama,baslangic,bitis,ilceSayisi,hicri}…],
     * "ilceSonGun":"…"|null,"katalog":ilçe sayısı,"hicriKesinSon":"YYYY-AA-GG","uyarilar":[…]}
     */
    public String veriOzetiJson(String ilceId) {
        JsonYazici j = new JsonYazici().nesne().ad("kumeler").dizi();
        for (VakitVerisi v : depo.kumeler()) {
            j.nesne().a("aciklama", v.aciklama == null ? "" : v.aciklama).a("baslangic", v.baslangic.toString())
                    .a("bitis", v.bitis.toString()).a("ilceSayisi", v.ilceler().size()).a("hicri", v.hicriVar())
                    .nesneBitir();
        }
        j.diziBitir().ad("ilceSonGun");
        Optional<LocalDate> son = ilceId == null ? Optional.<LocalDate>empty() : depo.sonGun(kaynak.veriKimligi(ilceId));
        if (son.isPresent()) j.d(son.get().toString());
        else j.bos();
        j.a("katalog", katalog.boyut()).a("hicriKesinSon", HicriTarih.kesinSon().toString());
        j.ad("uyarilar").dizi();
        for (String u : acilisUyarilari()) j.d(u);
        return j.diziBitir().nesneBitir().toString();
    }

    /** Kayıtlı veri dosyalarının adları (testler için). */
    synchronized List<String> kayitliDosyalar() {
        List<String> l = new ArrayList<>();
        if (dizin == null) return l;
        String[] a = dizin.list();
        if (a != null) {
            Arrays.sort(a);
            l.addAll(Arrays.asList(a));
        }
        return l;
    }
}
