package org.ezancr.app.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Bağımlılıksız küçük test çalıştırıcısı. {@code ./gradlew coreTest} ile çalışır; herhangi bir test başarısızsa
 * sıfırdan farklı kodla çıkar.
 */
public final class TestCalistirici {

    @FunctionalInterface
    interface Govde {
        void calistir() throws Exception;
    }

    private static final class Test {
        final String ad;
        final Govde govde;

        Test(String ad, Govde govde) {
            this.ad = ad;
            this.govde = govde;
        }
    }

    private final List<Test> testler = new ArrayList<>();

    void test(String ad, Govde g) {
        testler.add(new Test(ad, g));
    }

    public static void main(String[] args) {
        TestCalistirici t = new TestCalistirici();
        JsonTestleri.kaydet(t);
        IceAktarimTestleri.kaydet(t);
        MotorTestleri.kaydet(t);
        CizelgeTestleri.kaydet(t);
        HicriTestleri.kaydet(t);
        IlceTestleri.kaydet(t);
        ServisTestleri.kaydet(t);
        PlanlayiciTestleri.kaydet(t);
        RenkTestleri.kaydet(t);
        KibleTestleri.kaydet(t);
        KonumTakipTestleri.kaydet(t);
        LzmaTestleri.kaydet(t);
        String filtre = args.length > 0 ? args[0] : null;
        int gecti = 0, kaldi = 0;
        long bas = System.nanoTime();
        for (Test test : t.testler) {
            if (filtre != null && !test.ad.contains(filtre)) continue;
            try {
                test.govde.calistir();
                gecti++;
                System.out.println("  OK    " + test.ad);
            } catch (Throwable e) {
                kaldi++;
                System.out.println("  HATA  " + test.ad + "\n        " + e);
                for (StackTraceElement s : e.getStackTrace()) {
                    if (s.getClassName().startsWith("org.ezancr")) System.out.println("          at " + s);
                }
            }
        }
        long ms = (System.nanoTime() - bas) / 1_000_000;
        System.out.println();
        System.out.println("Toplam " + (gecti + kaldi) + " test: " + gecti + " geçti, " + kaldi + " başarısız (" + ms + " ms)");
        if (kaldi > 0 || gecti == 0) System.exit(1);
    }

    // ---- Doğrulama yardımcıları ----

    static void dogru(boolean b, String mesaj) {
        if (!b) throw new AssertionError(mesaj);
    }

    static void esit(Object beklenen, Object gercek, String mesaj) {
        if (!Objects.equals(beklenen, gercek)) {
            throw new AssertionError(mesaj + ": beklenen <" + beklenen + "> ama <" + gercek + ">");
        }
    }

    static void yakin(double beklenen, double gercek, double tolerans, String mesaj) {
        if (!(Math.abs(beklenen - gercek) <= tolerans)) {
            throw new AssertionError(mesaj + ": beklenen " + beklenen + " ± " + tolerans + " ama " + gercek);
        }
    }

    /** Gövde VeriHatasi atmalı; mesajı döner. */
    static VeriHatasi hataBekle(Govde g) throws Exception {
        try {
            g.calistir();
        } catch (VeriHatasi e) {
            return e;
        }
        throw new AssertionError("VeriHatasi bekleniyordu ama atılmadı");
    }
}
