package org.ezancr.app.core;

import java.util.Optional;

/** Kimliğe göre ilçe bulur (koordinatlar vakit motoru ve kıble için gerekir). */
public interface IlceKatalogu {
    Optional<Ilce> bul(String ilceId);

    /**
     * Vakit verisinin alınacağı kimlik. Birleşik ilçe (ör. Çankaya) üst kaydın kimliğini (9206) döndürür; bilinmeyen
     * ya da normal kimlik olduğu gibi döner.
     */
    default String veriKimligi(String ilceId) {
        return ilceId;
    }

    IlceKatalogu BOS = id -> Optional.empty();
}
