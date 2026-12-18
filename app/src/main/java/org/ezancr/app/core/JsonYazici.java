package org.ezancr.app.core;

import java.util.Locale;

/** Köprü yanıtları için çok küçük JSON yazıcı (bağımlılıksız). */
public final class JsonYazici {
    private final StringBuilder sb = new StringBuilder(256);
    /** Her iç içe düzey için "ilk öğe mi". */
    private final boolean[] ilk = new boolean[32];
    private int derinlik = -1;
    private boolean anahtarSonrasi;

    public JsonYazici nesne() {
        deger();
        sb.append('{');
        ilk[++derinlik] = true;
        return this;
    }

    public JsonYazici nesneBitir() {
        sb.append('}');
        derinlik--;
        return this;
    }

    public JsonYazici dizi() {
        deger();
        sb.append('[');
        ilk[++derinlik] = true;
        return this;
    }

    public JsonYazici diziBitir() {
        sb.append(']');
        derinlik--;
        return this;
    }

    public JsonYazici ad(String ad) {
        if (!ilk[derinlik]) sb.append(',');
        ilk[derinlik] = false;
        metin(sb, ad);
        sb.append(':');
        anahtarSonrasi = true;
        return this;
    }

    public JsonYazici d(String s) {
        deger();
        if (s == null) sb.append("null");
        else metin(sb, s);
        return this;
    }

    public JsonYazici d(boolean b) {
        deger();
        sb.append(b);
        return this;
    }

    public JsonYazici d(long n) {
        deger();
        sb.append(n);
        return this;
    }

    public JsonYazici d(double x) {
        deger();
        if (Double.isNaN(x) || Double.isInfinite(x)) sb.append("null");
        else sb.append(String.format(Locale.ROOT, "%.6f", x).replaceAll("0+$", "").replaceAll("\\.$", ""));
        return this;
    }

    public JsonYazici bos() {
        deger();
        sb.append("null");
        return this;
    }

    /** Kısayol: ad + metin değer. */
    public JsonYazici a(String ad, String s) {
        return ad(ad).d(s);
    }

    public JsonYazici a(String ad, boolean b) {
        return ad(ad).d(b);
    }

    public JsonYazici a(String ad, long n) {
        return ad(ad).d(n);
    }

    public JsonYazici a(String ad, double x) {
        return ad(ad).d(x);
    }

    private void deger() {
        if (anahtarSonrasi) {
            anahtarSonrasi = false;
            return;
        }
        if (derinlik >= 0) {
            if (!ilk[derinlik]) sb.append(',');
            ilk[derinlik] = false;
        }
    }

    @Override
    public String toString() {
        return sb.toString();
    }

    /** JSON metin değeri (tırnaklı, kaçışlı). */
    public static void metin(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    // U+2028/2029 JS kaynak kodunda satır sonudur; evaluateJavascript'e gömülürken kaçır.
                    if (c < 0x20 || c == ' ' || c == ' ') {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }
}
