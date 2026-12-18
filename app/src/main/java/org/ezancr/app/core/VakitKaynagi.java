package org.ezancr.app.core;

import java.time.LocalDate;
import java.util.Optional;

/**
 * Vakit kaynağı: (ilçe, tarih) → o günün 6 vakti ya da "veri yok" ({@link Optional#empty()}).
 * Uygulamalar: {@link VeriDeposu} (içe aktarılmış veri), {@link VakitMotoru} (yerleşik motor),
 * {@link BilesikKaynak} (önce veri, yoksa motor).
 */
public interface VakitKaynagi {
    Optional<GunlukVakitler> gunluk(String ilceId, LocalDate tarih);
}
