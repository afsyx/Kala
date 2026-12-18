package org.ezancr.app.core;

/**
 * Kıble hesabı. Saf Java; android.* yok.
 *
 * <ul>
 *   <li>{@link #kibleAcisi}: Kâbe'ye büyük daire (great-circle) ilk yön açısı, Coğrafi Kuzey'den saat yönünde.</li>
 *   <li>{@link #fark}: en kısa işaretli açı farkı, [-180, 180).</li>
 *   <li>{@link Yumusatici}: birim çember üzerinde üstel yumuşatma (0°/360° sınırında ters tur yok).</li>
 *   <li>{@link Hizalama}: histerezisli hizalanma eşiği (sınırda titreşip durmasın).</li>
 *   <li>{@link Parazit}: manyetik alan şiddetine göre histerezisli parazit uyarısı.</li>
 * </ul>
 */
public final class Kible {

    /** Kâbe koordinatları. */
    public static final double KABE_ENLEM = 21.422487;
    public static final double KABE_BOYLAM = 39.826206;

    /** Hizalanma: |fark| bu değere inince hizalı sayılır. */
    public static final double HIZA_GIRIS = 3.0;
    /** Hizalı durumdan çıkmak için |fark| bu değeri aşmalı. */
    public static final double HIZA_CIKIS = 5.0;

    /** Parazit uyarısı: alan şiddeti (µT) bunu aşınca açılır. */
    public static final double PARAZIT_GIRIS = 78.0;
    /** Parazit uyarısı bunun altına inince kapanır. */
    public static final double PARAZIT_CIKIS = 72.0;

    private Kible() {
    }

    /** Açıyı [0, 360) aralığına getirir. NaN/sonsuz değer NaN döner. */
    public static double normalize(double derece) {
        if (Double.isNaN(derece) || Double.isInfinite(derece)) return Double.NaN;
        double a = derece % 360.0;
        if (a < 0) a += 360.0;
        if (a >= 360.0) a -= 360.0; // -1e-15 % 360 + 360 == 360.0 olabilir
        return a;
    }

    /**
     * (enlem1, boylam1) noktasından (enlem2, boylam2) noktasına büyük daire boyunca çıkış yönü (derece, [0, 360),
     * Coğrafi Kuzey = 0, saat yönünde artar).
     *
     * θ = atan2( sin Δλ · cos φ2 , cos φ1 · sin φ2 − sin φ1 · cos φ2 · cos Δλ )
     */
    public static double ilkYon(double enlem1, double boylam1, double enlem2, double boylam2) {
        double f1 = Math.toRadians(enlem1);
        double f2 = Math.toRadians(enlem2);
        double dl = Math.toRadians(boylam2 - boylam1);
        double y = Math.sin(dl) * Math.cos(f2);
        double x = Math.cos(f1) * Math.sin(f2) - Math.sin(f1) * Math.cos(f2) * Math.cos(dl);
        return normalize(Math.toDegrees(Math.atan2(y, x)));
    }

    /** Verilen konumdan Kâbe'nin yönü (Coğrafi Kuzey'e göre, derece). */
    public static double kibleAcisi(double enlem, double boylam) {
        return ilkYon(enlem, boylam, KABE_ENLEM, KABE_BOYLAM);
    }

    /**
     * En kısa işaretli fark: mevcut açıdan hedefe en kısa yoldan dönmek için gereken açı. Sonuç [-180, 180);
     * pozitif = saat yönünde (sağa). Formül: ((hedef − mevcut + 540) mod 360) − 180.
     */
    public static double fark(double hedef, double mevcut) {
        double h = normalize(hedef);
        double m = normalize(mevcut);
        return ((h - m + 540.0) % 360.0) - 180.0;
    }

    /** Manyetik yön + sapma (doğu pozitif) → Coğrafi (gerçek) yön. */
    public static double cografiYon(double manyetikYon, double sapma) {
        return normalize(manyetikYon + sapma);
    }

    /**
     * Birim çember üzerinde üstel yumuşatıcı. Açıyı doğrudan ortalamak 359° ile 1° arasında 180° verir; burada
     * (sin, cos) bileşenleri ayrı ayrı yumuşatılıp atan2 ile açıya dönülür.
     */
    public static final class Yumusatici {
        private final double alfa;
        private double s;
        private double c;
        private boolean bos = true;

        /** @param alfa 0 &lt; alfa ≤ 1; yeni örneğin ağırlığı (1 = yumuşatma yok). */
        public Yumusatici(double alfa) {
            if (!(alfa > 0 && alfa <= 1)) throw new IllegalArgumentException("alfa (0,1] olmalı: " + alfa);
            this.alfa = alfa;
        }

        /** Yeni örneği ekler, yumuşatılmış açıyı ([0, 360)) döner. */
        public double ekle(double derece) {
            double r = Math.toRadians(derece);
            if (bos) {
                s = Math.sin(r);
                c = Math.cos(r);
                bos = false;
            } else {
                s += alfa * (Math.sin(r) - s);
                c += alfa * (Math.cos(r) - c);
            }
            return deger();
        }

        /** Son yumuşatılmış açı; henüz örnek yoksa NaN. */
        public double deger() {
            if (bos) return Double.NaN;
            return normalize(Math.toDegrees(Math.atan2(s, c)));
        }

        public void sifirla() {
            bos = true;
        }
    }

    /** Histerezisli hizalanma: |fark| ≤ giriş → hizalı; hizalıyken |fark| > çıkış → değil. */
    public static final class Hizalama {
        private final double giris;
        private final double cikis;
        private boolean hizali;

        public Hizalama() {
            this(HIZA_GIRIS, HIZA_CIKIS);
        }

        public Hizalama(double giris, double cikis) {
            if (!(giris > 0 && cikis >= giris)) throw new IllegalArgumentException("eşikler geçersiz");
            this.giris = giris;
            this.cikis = cikis;
        }

        /** @return yeni durum (true = hizalı). */
        public boolean guncelle(double yon, double kible) {
            double d = Math.abs(fark(kible, yon));
            hizali = hizali ? d <= cikis : d <= giris;
            return hizali;
        }

        public boolean hizali() {
            return hizali;
        }

        public void sifirla() {
            hizali = false;
        }
    }

    /** Manyetik alan şiddeti (µT) için histerezisli parazit uyarısı. */
    public static final class Parazit {
        private boolean var;

        /** Alan vektörü bileşenlerinden şiddet (µT). */
        public static double siddet(double x, double y, double z) {
            return Math.sqrt(x * x + y * y + z * z);
        }

        /** @return yeni durum (true = parazit var). */
        public boolean guncelle(double siddetMikroTesla) {
            var = var ? siddetMikroTesla >= PARAZIT_CIKIS : siddetMikroTesla > PARAZIT_GIRIS;
            return var;
        }

        public boolean var() {
            return var;
        }

        public void sifirla() {
            var = false;
        }
    }
}
