package org.ezancr.app;

import android.app.Application;
import android.content.res.Configuration;

/**
 * Uygulama sınıfı: sistem açık/koyu tema değiştiğinde ("widget" ayarı "sistem" ise) widget'ları anında yeniler.
 */
public final class KalaUygulama extends Application {
    private int sonGece = -1;

    @Override
    public void onCreate() {
        super.onCreate();
        Ayar.gec(this); // Arayüz ayarları okumadan önce eski ayarları taşı.
        sonGece = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        int gece = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (gece != sonGece) {
            sonGece = gece;
            if ("sistem".equals(Ayar.p(this).getString("widget", "sistem")) && Widgetlar.sayi(this) > 0) {
                Zamanlayici.tazele(this, "sistem-tema");
            }
        }
    }
}
