package org.ezancr.app;

import android.content.Context;
import android.icu.text.DateFormatSymbols;
import android.icu.util.IslamicCalendar;

import org.ezancr.app.core.JsonYazici;

import java.util.Locale;

/**
 * 79 Android dili için {@code assets/diller.dat} (BOCU-lite + {@link VarlikPaketi}) ve ICU CLDR okuyucu.
 * Ayar {@code dil} boşsa sistem dilini izler; desteklenmeyen dillerde İngilizce ({@code en}) döner.
 */
final class Dil {
    private Dil() {}

    private static volatile boolean yuklendi;
    private static String[] kodlar, adlar;
    private static boolean[] rtller;
    private static String[][] metinler;

    private static Locale localeFor(String kod) {
        String tag = "no".equals(kod) ? "nb" : "tl".equals(kod) ? "fil" : kod;
        return Locale.forLanguageTag(tag);
    }

    private static String[] icuHicriAylar(Locale loc) {
        try {
            String[] m = new DateFormatSymbols(new IslamicCalendar(), loc).getMonths();
            if (m != null && m.length >= 12) return m;
        } catch (Throwable ignored) {}
        return null;
    }

    private static String yerliAd(String kod) {
        try {
            Locale loc = localeFor(kod);
            String s = loc.getDisplayName(loc);
            if (s != null && !s.isEmpty()) {
                return s.substring(0, 1).toUpperCase(loc) + s.substring(1);
            }
        } catch (Throwable ignored) {}
        return kod;
    }

    private static void yukle(Context c) {
        if (yuklendi) return;
        synchronized (Dil.class) {
            if (yuklendi) return;
            try {
                byte[] b = VarlikPaketi.baytlar(c.getApplicationContext(), "diller.dat");
                int pos = 0;
                int nDil = b[pos++] & 0xFF;
                int toplamAn = ((b[pos++] & 0xFF) << 8) | (b[pos++] & 0xFF);
                int nAtla = b[pos++] & 0xFF;
                boolean[] atla = new boolean[toplamAn];
                for (int i = 0; i < nAtla; i++) {
                    int idxA = b[pos++] & 0xFF;
                    if (idxA < toplamAn) atla[idxA] = true;
                }
                int n1b = b[pos++] & 0xFF;
                char[] tekC = new char[n1b];
                for (int i = 0; i < n1b; i++) tekC[i] = (char) (((b[pos++] & 0xFF) << 8) | (b[pos++] & 0xFF));
                int nPg = b[pos++] & 0xFF;
                int[] pgC = new int[nPg];
                for (int i = 0; i < nPg; i++) pgC[i] = (b[pos++] & 0xFF) << 8;
                String[] k = new String[nDil];
                String[] a = new String[nDil];
                boolean[] r = new boolean[nDil];
                int[] bases = new int[nDil];
                for (int i = 0; i < nDil; i++) {
                    int s0 = pos;
                    while (b[pos] != 0) pos++;
                    k[i] = new String(b, s0, pos - s0, java.nio.charset.StandardCharsets.US_ASCII);
                    pos++;
                    int rb = ((b[pos++] & 0xFF) << 8) | (b[pos++] & 0xFF);
                    r[i] = (rb & 0x8000) != 0;
                    bases[i] = rb & 0x7FFF;
                    a[i] = yerliAd(k[i]);
                }
                String[][] m = new String[nDil][toplamAn];
                StringBuilder sb = new StringBuilder(64);
                int pgBas = 2 + n1b, pgSon = pgBas + nPg;
                for (int i = 0; i < nDil; i++) {
                    int base = bases[i];
                    String[] hicri = icuHicriAylar(localeFor(k[i]));
                    for (int j = 0; j < toplamAn; j++) {
                        if (j >= 7 && j <= 18) {
                            m[i][j] = (hicri != null && hicri[j - 7] != null) ? hicri[j - 7] : "";
                            continue;
                        }
                        if (atla[j]) {
                            m[i][j] = "";
                            continue;
                        }
                        sb.setLength(0);
                        while (true) {
                            int v = b[pos++] & 0xFF;
                            if (v == 0) break;
                            if (v == 1) {
                                int cp = ((b[pos++] & 0xFF) << 8) | (b[pos++] & 0xFF);
                                sb.append((char) cp);
                            } else if (v >= 2 && v < pgBas) {
                                sb.append(tekC[v - 2]);
                            } else if (v >= pgBas && v < pgSon) {
                                sb.append((char) (pgC[v - pgBas] | (b[pos++] & 0xFF)));
                            } else if (v < 0x80) {
                                sb.append((char) v);
                            } else {
                                sb.append((char) (base + (v - 0x80)));
                            }
                        }
                        m[i][j] = sb.toString();
                    }
                }
                kodlar = k;
                adlar = a;
                rtller = r;
                metinler = m;
            } catch (Exception e) {
                kodlar = new String[] {"tr"};
                adlar = new String[] {"Türkçe"};
                rtller = new boolean[] {false};
                metinler = new String[1][0];
            }
            yuklendi = true;
        }
    }

    private static int indeks(Context c, String kod) {
        yukle(c);
        for (int i = 0; i < kodlar.length; i++) if (kodlar[i].equals(kod)) return i;
        return -1;
    }

    static String etkinKod(Context c) {
        String ayar = Ayar.p(c).getString("dil", "");
        if (!ayar.isEmpty() && indeks(c, ayar) >= 0) return ayar;
        String sys = Locale.getDefault().getLanguage();
        if ("in".equals(sys)) sys = "id";
        else if ("iw".equals(sys)) sys = "he";
        else if ("nb".equals(sys) || "nn".equals(sys)) sys = "no";
        else if ("fil".equals(sys)) sys = "tl";
        if (indeks(c, sys) >= 0) return sys;
        return indeks(c, "en") >= 0 ? "en" : "tr";
    }

    static String vakitAdi(Context c, int i) {
        return t(c, i);
    }

    static String hicriAy(Context c, int ay) {
        return ay >= 1 && ay <= 12 ? t(c, 6 + ay) : "";
    }

    static String t(Context c, int id, Object... args) {
        String kod = etkinKod(c);
        int idx = indeks(c, kod);
        if (idx < 0 || id < 0 || id >= metinler[idx].length) return "";
        String s = metinler[idx][id];
        for (int i = 0; i < args.length; i++) {
            s = s.replace("{" + i + "}", String.valueOf(args[i]));
        }
        return s;
    }

    static String jsJson(Context c) {
        yukle(c);
        String ayar = Ayar.p(c).getString("dil", "");
        String kod = etkinKod(c);
        int idx = Math.max(0, indeks(c, kod));
        JsonYazici j = new JsonYazici().nesne()
                .a("kod", kod).a("ayar", ayar).a("rtl", rtller[idx]).ad("diller").dizi();
        for (int i = 0; i < kodlar.length; i++) j.dizi().d(kodlar[i]).d(adlar[i]).diziBitir();
        j.diziBitir().ad("metinler").dizi();
        for (String s : metinler[idx]) j.d(s);
        return j.diziBitir().nesneBitir().toString();
    }
}
