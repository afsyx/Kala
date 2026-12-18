package org.ezancr.app.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Vakit verisi doğrulanamadığında atılır. Mesajlar Türkçe ve kullanıcıya gösterilebilir.
 * {@link #getMessage()} özet + ilk birkaç ayrıntıyı içerir; {@link #ayrintilar()} tam listedir (en fazla
 * {@link #EN_FAZLA} madde).
 */
public final class VeriHatasi extends Exception {
    private static final long serialVersionUID = 1L;
    public static final int EN_FAZLA = 20;

    private final List<String> ayrintilar;

    public VeriHatasi(String mesaj) {
        this(Collections.singletonList(mesaj));
    }

    public VeriHatasi(List<String> ayrintilar) {
        super(ozet(ayrintilar));
        this.ayrintilar = Collections.unmodifiableList(new ArrayList<>(ayrintilar));
    }

    public List<String> ayrintilar() {
        return ayrintilar;
    }

    private static String ozet(List<String> a) {
        if (a.size() == 1) return a.get(0);
        StringBuilder sb = new StringBuilder("Dosyada ").append(a.size() >= EN_FAZLA ? "en az " : "")
                .append(a.size()).append(" sorun bulundu:");
        for (int i = 0; i < Math.min(5, a.size()); i++) sb.append("\n• ").append(a.get(i));
        if (a.size() > 5) sb.append("\n• …");
        return sb.toString();
    }
}
