package org.ezancr.app.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Küçük, bağımlılıksız JSON okuyucu (RFC 8259). Nesne → {@link LinkedHashMap}, dizi → {@link ArrayList},
 * sayı → {@link Double}, metin → {@link String}, true/false → {@link Boolean}, null → {@code null}.
 * Hatalarda Türkçe mesajlı {@link VeriHatasi} atar (satır/sütun ile).
 */
public final class Json {
    private static final int EN_DERIN = 64;

    private final String s;
    private int i;

    private Json(String s) {
        this.s = s;
    }

    public static Object oku(String metin) throws VeriHatasi {
        if (metin == null) throw new VeriHatasi("Dosya boş.");
        Json j = new Json(metin);
        if (!metin.isEmpty() && metin.charAt(0) == (char) 0xFEFF) j.i = 1; // UTF-8 BOM
        j.bosluk();
        if (j.i >= metin.length()) throw new VeriHatasi("Dosya boş.");
        Object v = j.deger(0);
        j.bosluk();
        if (j.i < metin.length()) throw j.hata("Fazla içerik");
        return v;
    }

    private Object deger(int derinlik) throws VeriHatasi {
        if (derinlik > EN_DERIN) throw hata("Çok derin");
        if (i >= s.length()) throw hata("Dosya bitti");
        char c = s.charAt(i);
        switch (c) {
            case '{': return nesne(derinlik);
            case '[': return dizi(derinlik);
            case '"': return metin();
            case 't': sabit("true"); return Boolean.TRUE;
            case 'f': sabit("false"); return Boolean.FALSE;
            case 'n': sabit("null"); return null;
            default:
                if (c == '-' || (c >= '0' && c <= '9')) return sayi();
                throw hata("Geçersiz '" + c + "'");
        }
    }

    private Map<String, Object> nesne(int d) throws VeriHatasi {
        Map<String, Object> m = new LinkedHashMap<>();
        i++;
        bosluk();
        if (bak() == '}') { i++; return m; }
        while (true) {
            bosluk();
            if (bak() != '"') throw hata("\" gerekli");
            String k = metin();
            bosluk();
            if (bak() != ':') throw hata(": gerekli");
            i++;
            bosluk();
            Object v = deger(d + 1);
            if (m.containsKey(k)) throw hata("iki kez: " + k);
            m.put(k, v);
            bosluk();
            char c = bak();
            i++;
            if (c == '}') return m;
            if (c != ',') { i--; throw hata(",/} gerekli"); }
        }
    }

    private List<Object> dizi(int d) throws VeriHatasi {
        List<Object> l = new ArrayList<>();
        i++;
        bosluk();
        if (bak() == ']') { i++; return l; }
        while (true) {
            bosluk();
            l.add(deger(d + 1));
            bosluk();
            char c = bak();
            i++;
            if (c == ']') return l;
            if (c != ',') { i--; throw hata(",/] gerekli"); }
        }
    }

    private String metin() throws VeriHatasi {
        i++;
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (i >= s.length()) throw hata("Kapanmamış \"");
            char c = s.charAt(i++);
            if (c == '"') return sb.toString();
            if (c < 0x20) { i--; throw hata("Kontrol kar."); }
            if (c != '\\') { sb.append(c); continue; }
            if (i >= s.length()) throw hata("Kapanmamış \"");
            char e = s.charAt(i++);
            switch (e) {
                case '"': sb.append('"'); break;
                case '\\': sb.append('\\'); break;
                case '/': sb.append('/'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case 'n': sb.append('\n'); break;
                case 'r': sb.append('\r'); break;
                case 't': sb.append('\t'); break;
                case 'u':
                    if (i + 4 > s.length()) throw hata("Eksik \\u");
                    try {
                        sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    } catch (NumberFormatException ex) {
                        throw hata("Geçersiz \\u");
                    }
                    i += 4;
                    break;
                default:
                    i--;
                    throw hata("Geçersiz \\" + e);
            }
        }
    }

    private Double sayi() throws VeriHatasi {
        int b = i;
        if (bak() == '-') i++;
        if (bak() == '0') {
            i++;
        } else if (rakam()) {
            while (rakam()) i++;
        } else {
            throw hata("Geçersiz sayı");
        }
        if (bak() == '.') {
            i++;
            if (!rakam()) throw hata("Geçersiz sayı");
            while (rakam()) i++;
        }
        if (bak() == 'e' || bak() == 'E') {
            i++;
            if (bak() == '+' || bak() == '-') i++;
            if (!rakam()) throw hata("Geçersiz sayı");
            while (rakam()) i++;
        }
        return Double.valueOf(s.substring(b, i));
    }

    private boolean rakam() {
        char c = bak();
        return c >= '0' && c <= '9';
    }

    private void sabit(String w) throws VeriHatasi {
        if (!s.startsWith(w, i)) throw hata("Beklenmeyen değer");
        i += w.length();
    }

    private char bak() {
        return i < s.length() ? s.charAt(i) : '\0';
    }

    private void bosluk() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++;
            else break;
        }
    }

    private VeriHatasi hata(String m) {
        int satir = 1, sutun = 1;
        for (int k = 0; k < Math.min(i, s.length()); k++) {
            if (s.charAt(k) == '\n') { satir++; sutun = 1; } else sutun++;
        }
        if (i >= s.length() && !m.startsWith("Dosya")) m = m + " (bitti)";
        return new VeriHatasi("JSON okunamadı, satır " + satir + ":" + sutun + ": " + m);
    }
}
