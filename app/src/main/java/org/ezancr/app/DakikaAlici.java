package org.ezancr.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Widget geri sayımının dakikalık yenilemesi (dışa kapalı). Alarm uyandırmasız (RTC): ekran kapalıyken cihazı
 * uyandırmaz; cihaz uyanınca bekleyen alarm hemen gelir. Yalnız widget'lar yeniden çizilir, planlayıcıya dokunulmaz.
 *
 * <p>Yalnız "Geri sayımı yürüten: Uygulama" seçiliyken kurulur (Ayar.sayac). Neden bu seçenek var: bazı başlatıcılar (ör. HyperOS / Poco X8 Pro) widget Chronometer'ını farklı bir saatle
 * işletiyor; geri sayım saatlerce fazla görünüyordu (07:49 yerine 26:30).
 */
public final class DakikaAlici extends BroadcastReceiver {
    static final String EYLEM = "org.ezancr.app.DAKIKA";

    @Override
    public void onReceive(Context c, Intent i) {
        if (!EYLEM.equals(i.getAction())) return;
        Zamanlayici.dakika(c, goAsync());
    }
}
