package org.ezancr.app.core;

import java.util.Arrays;
import java.util.Base64;

final class LzmaTestleri {
    static void kaydet(TestCalistirici t) {
        t.test("lzma: kısa ve tekrarlı UTF-8 metin açılır", () -> {
            byte[] ham1 = Base64.getDecoder().decode("S2FsYSAtIE5hbWF6IFZha2l0bGVyaQ==");
            byte[] lz1 = yama(Base64.getDecoder().decode("XQAAAAT//////////wAlmEmGISQtOd7mhlC1AnwG4STo8FXNK0k6oLH/+QKgAA=="), ham1.length);
            if (!Arrays.equals(ham1, Lzma.ac(lz1))) throw new AssertionError("lz1 eslesmedi");

            byte[] ham2 = Base64.getDecoder().decode("xLBtc2FrIDA1OjEyIMK3IEfDvG5lxZ8gMDY6NDggwrcgw5bEn2xlIDEzOjAyIMK3INin2YTYudix2KjZitipIMK3IOS4reaWhwrEsG1zYWsgMDU6MTIgwrcgR8O8bmXFnyAwNjo0OCDCtyDDlsSfbGUgMTM6MDIgwrcg2KfZhNi52LHYqNmK2Kkgwrcg5Lit5paHCsSwbXNhayAwNToxMiDCtyBHw7xuZcWfIDA2OjQ4IMK3IMOWxJ9sZSAxMzowMiDCtyDYp9mE2LnYsdio2YrYqSDCtyDkuK3mlocKxLBtc2FrIDA1OjEyIMK3IEfDvG5lxZ8gMDY6NDggwrcgw5bEn2xlIDEzOjAyIMK3INin2YTYudix2KjZitipIMK3IOS4reaWhwrEsG1zYWsgMDU6MTIgwrcgR8O8bmXFnyAwNjo0OCDCtyDDlsSfbGUgMTM6MDIgwrcg2KfZhNi52LHYqNmK2Kkgwrcg5Lit5paHCsSwbXNhayAwNToxMiDCtyBHw7xuZcWfIDA2OjQ4IMK3IMOWxJ9sZSAxMzowMiDCtyDYp9mE2LnYsdio2YrYqSDCtyDkuK3mlocKxLBtc2FrIDA1OjEyIMK3IEfDvG5lxZ8gMDY6NDggwrcgw5bEn2xlIDEzOjAyIMK3INin2YTYudix2KjZitipIMK3IOS4reaWhwrEsG1zYWsgMDU6MTIgwrcgR8O8bmXFnyAwNjo0OCDCtyDDlsSfbGUgMTM6MDIgwrcg2KfZhNi52LHYqNmK2Kkgwrcg5Lit5paHCsSwbXNhayAwNToxMiDCtyBHw7xuZcWfIDA2OjQ4IMK3IMOWxJ9sZSAxMzowMiDCtyDYp9mE2LnYsdio2YrYqSDCtyDkuK3mlocKxLBtc2FrIDA1OjEyIMK3IEfDvG5lxZ8gMDY6NDggwrcgw5bEn2xlIDEzOjAyIMK3INin2YTYudix2KjZitipIMK3IOS4reaWhwrEsG1zYWsgMDU6MTIgwrcgR8O8bmXFnyAwNjo0OCDCtyDDlsSfbGUgMTM6MDIgwrcg2KfZhNi52LHYqNmK2Kkgwrcg5Lit5paHCsSwbXNhayAwNToxMiDCtyBHw7xuZcWfIDA2OjQ4IMK3IMOWxJ9sZSAxMzowMiDCtyDYp9mE2LnYsdio2YrYqSDCtyDkuK3mlocK");
            byte[] lz2 = yama(Base64.getDecoder().decode("XQAAAAT//////////wBiLAmnMyovo5MRoHeWl5WyLZXs/mSbQ0LlwZlPNCzFO+LvTMU74o5eHwKt+2HXll8UU5e0t8/sca8/2OvAR4hlndWfRJgn+EDsprZgXzef//+3fgAA"), ham2.length);
            if (!Arrays.equals(ham2, Lzma.ac(lz2))) throw new AssertionError("lz2 eslesmedi");
        });
        t.test("lzma: bozuk başlık reddedilir", () -> {
            try {
                Lzma.ac(new byte[] {1, 2, 3});
                throw new AssertionError("Hata bekleniyordu");
            } catch (IllegalArgumentException beklenen) {
                // beklenen
            }
        });
    }

    private static byte[] yama(byte[] lz, int boyut) {
        long b = boyut;
        for (int i = 0; i < 8; i++) lz[5 + i] = (byte) ((b >>> (8 * i)) & 0xFF);
        return lz;
    }
}
