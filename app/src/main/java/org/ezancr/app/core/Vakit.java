package org.ezancr.app.core;

/** Günün altı vakti, gün içindeki sırasıyla. {@link #ordinal()} = dizi indeksi. */
public enum Vakit {
    IMSAK("İmsak"),
    GUNES("Güneş"),
    OGLE("Öğle"),
    IKINDI("İkindi"),
    AKSAM("Akşam"),
    YATSI("Yatsı");

    /** Ekranda gösterilecek Türkçe ad. */
    public final String ad;

    Vakit(String ad) {
        this.ad = ad;
    }

    private static final Vakit[] HEPSI = values();

    public static Vakit ile(int indeks) {
        return HEPSI[indeks];
    }

    /** Sıradaki vakit; Yatsı'dan sonra null (ertesi günün İmsak'ı ayrıca ele alınır). */
    public Vakit sonraki() {
        return ordinal() + 1 < HEPSI.length ? HEPSI[ordinal() + 1] : null;
    }
}
